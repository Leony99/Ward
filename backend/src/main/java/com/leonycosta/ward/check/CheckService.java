package com.leonycosta.ward.check;

import com.leonycosta.ward.alert.AlertService;
import com.leonycosta.ward.alert.AlertType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

// A check cycle (called every minute by Cloud Scheduler, or by the @Scheduled job in the local profile):
//
//   1. takes the components with a url (MonitoredComponentCache, without hitting the database every minute);
//   2. for a component not yet in memory (Ward just started), reads its last event from the database, to know whether
//      an outage had already been alerted;
//   3. checks all of them at the same time, each in a virtual thread (a slow component does not delay the others);
//   4. applies the AlertRule, keeps the new state in memory, records ONLY the changes in the database and alerts the
//      channels.
//
// If a cycle is still running when another one is requested, the second is ignored (returns false).
@Service
public class CheckService {

    private static final Logger log = LoggerFactory.getLogger(CheckService.class);

    private final MonitoredComponentCache cache;
    private final CurrentState state;
    private final Checker checker;
    private final AlertRule rule;
    private final StatusEventRepository events;
    private final AlertService alerts;
    private final Clock clock;
    private final AtomicBoolean running = new AtomicBoolean(false);
    // ceiling for each check: HttpChecker already stops at 10 s; this protects against a checker that hangs
    private final Duration perComponentTimeout;

    public CheckService(MonitoredComponentCache cache, CurrentState state, Checker checker, AlertRule rule,
                        StatusEventRepository events, AlertService alerts, Clock clock,
                        @Value("${ward.check.per-component-timeout:20s}") Duration perComponentTimeout) {
        this.perComponentTimeout = perComponentTimeout;
        this.cache = cache;
        this.state = state;
        this.checker = checker;
        this.rule = rule;
        this.events = events;
        this.alerts = alerts;
        this.clock = clock;
    }

    public boolean checkAll() {
        if (!running.compareAndSet(false, true)) {
            return false;
        }
        try {
            long generation = state.generation();
            List<MonitoredComponent> components = cache.components();
            List<CheckResult> results = checkInParallel(components);

            List<StatusEvent> newEvents = new ArrayList<>();
            List<Runnable> notifications = new ArrayList<>();
            for (int i = 0; i < components.size(); i++) {
                MonitoredComponent component = components.get(i);
                // removed or with a new url during the cycle: this result is no longer valid
                if (state.forgottenSince(component.componentId(), generation)) {
                    continue;
                }
                CheckResult r = results.get(i);
                ComponentState current = state.of(component.componentId()).orElse(null);
                if (current == null) {
                    try {
                        current = load(component);
                    } catch (RuntimeException e) {
                        // without knowing whether the outage was already alerted, better not to decide anything now:
                        // the component sits out this cycle and is loaded again in the next one (the others carry on)
                        log.warn("Could not load the history of component {}: {}", component.componentId(), e.getMessage());
                        continue;
                    }
                }
                Decision d = rule.decide(current, r);
                // check and save together: if the component was forgotten a moment ago, the decision is discarded
                if (!state.saveUnlessForgotten(component.componentId(), d.next(), generation)) {
                    continue;
                }

                d.record().ifPresent(status -> newEvents.add(new StatusEvent(component.componentId(), component.url(),
                        status, status == ComponentStatus.DOWN ? d.next().downSince() : r.at(), r.httpStatus(), r.error(),
                        r.latencyMs())));
                d.alert().ifPresent(type -> notifications.add(() -> alerts.send(component, type, r.httpStatus(), r.error(),
                        r.at(), type == AlertType.RECOVERED ? d.downFor() : null)));
            }
            record(newEvents);
            // alerts go out even if recording failed: memory already marked the outage as alerted, so skipping the
            // alert now would mean never alerting. An alert that fails does not stop the others.
            notifications.forEach(CheckService::notifySafely);
            state.markCheck(clock.instant());
            state.clearForgottenUpTo(generation);
            return true;
        } finally {
            running.set(false);
        }
    }

    private static void notifySafely(Runnable notification) {
        try {
            notification.run();
        } catch (RuntimeException e) {
            log.warn("An alert was not sent: {}", e.getMessage());
        }
    }

    // History is secondary: if the database is down, the cycle carries on (the status is still right in memory)
    private void record(List<StatusEvent> newEvents) {
        if (newEvents.isEmpty()) {
            return;
        }
        try {
            events.saveAll(newEvents);
        } catch (RuntimeException e) {
            log.warn("Could not record {} status event(s): {}", newEvents.size(), e.getMessage());
        }
    }

    // First time the component shows up since Ward started: the last event for the current url tells whether it was
    // down (with the outage already alerted) and whether it already has history
    private ComponentState load(MonitoredComponent component) {
        return events.findFirstByComponentIdAndUrlOrderByOccurredAtDesc(component.componentId(), component.url())
                .map(e -> ComponentState.initial(e.getStatus() == ComponentStatus.DOWN, e.getOccurredAt(), true))
                .orElseGet(() -> ComponentState.initial(false, null, false));
    }

    private List<CheckResult> checkInParallel(List<MonitoredComponent> components) {
        List<Callable<CheckResult>> tasks = components.stream()
                .<Callable<CheckResult>>map(c -> () -> checkOne(c))
                .toList();
        List<CheckResult> results = new ArrayList<>(components.size());
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<CheckResult>> futures =
                    executor.invokeAll(tasks, perComponentTimeout.toMillis(), TimeUnit.MILLISECONDS);
            for (Future<CheckResult> future : futures) {
                results.add(result(future));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Check cycle interrupted", e);
        }
        return results;
    }

    // One check, with its own time measured: if the checker breaks (a bug, not the component being down), the result
    // is "down" with the time it actually took
    private CheckResult checkOne(MonitoredComponent component) {
        Instant at = clock.instant();
        long start = System.nanoTime();
        try {
            return checker.check(component.url());
        } catch (RuntimeException e) {
            log.warn("Check of {} failed unexpectedly: {}", component.componentId(), e.toString());
            return new CheckResult(false, null, "check error",
                    Duration.ofNanos(System.nanoTime() - start).toMillis(), at);
        }
    }

    // Cancelled = it waited until the ceiling (invokeAll cancels whoever goes past it)
    private CheckResult result(Future<CheckResult> future) {
        Instant now = clock.instant();
        try {
            return future.get();
        } catch (CancellationException e) {
            return new CheckResult(false, null, "timed out", perComponentTimeout.toMillis(), now);
        } catch (ExecutionException e) {
            log.warn("Check failed unexpectedly: {}", e.getCause().toString());
            return new CheckResult(false, null, "check error", 0, now);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new CheckResult(false, null, "check interrupted", 0, now);
        }
    }
}
