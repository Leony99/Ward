package com.leonycosta.ward.check;

import com.leonycosta.ward.alert.AlertService;
import com.leonycosta.ward.alert.Report;
import com.leonycosta.ward.alert.ReportLine;
import com.leonycosta.ward.alert.ReportPolicy;
import com.leonycosta.ward.alert.RunReason;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

// A tick (POST /internal/check, called every 5 minutes by Cloud Scheduler, or every minute by @Scheduled in the
// local profile):
//
//   1. takes the monitored projects (MonitoredComponentCache, without hitting the database on every tick) and picks
//      the due ones (DueProjects): a slot between the previous tick and now, just saved, or warming up after a start;
//   2. runs them all at the same time, each in a virtual thread; inside a project, every component is checked at the
//      same time, and the ones that failed are checked once more after ward.check.retry-delay;
//   3. applies the StatusRule, keeps the new state in memory and records ONLY the changes in the database;
//   4. sends one report per project, if the ReportPolicy says so.
//
// A component not yet in memory (Ward just started) first reads its last event from the database, to know whether
// its outage was already reported. If a tick is still running when another one arrives, the second is ignored.
//
// "Check now" (checkNow, the card's button) runs one project right away, under the same lock as the tick: it waits
// for a running tick to finish, and a tick that arrives meanwhile is ignored (its window reaches back, so the next
// tick still runs the slots it would have run). One run at a time keeps the "forgotten" bookkeeping of CurrentState
// simple: no run can still be using a generation that another one already cleared.
@Service
public class CheckService {

    private static final Logger log = LoggerFactory.getLogger(CheckService.class);
    // the window of the first tick after a start, and the most a window looks back after a pause
    static final Duration FIRST_WINDOW = Duration.ofMinutes(5);
    static final Duration LONGEST_WINDOW = Duration.ofMinutes(15);
    // how long "check now" waits for a running tick (a tick takes at most ~45 s: 20 s, the retry delay and 20 s)
    static final Duration MANUAL_WAIT = Duration.ofSeconds(60);

    // What "check now" did
    public enum Manual { RAN, NOTHING_TO_CHECK, BUSY }

    private final MonitoredComponentCache cache;
    private final CurrentState state;
    private final Checker checker;
    private final StatusRule rule;
    private final StatusEventRepository events;
    private final AlertService alerts;
    private final Clock clock;
    private final ReentrantLock running = new ReentrantLock();
    // ceiling for each check: HttpChecker already stops at 10 s; this protects against a checker that hangs
    private final Duration perComponentTimeout;
    private final Duration retryDelay;
    private volatile Instant previousTick;

    public CheckService(MonitoredComponentCache cache, CurrentState state, Checker checker, StatusRule rule,
                        StatusEventRepository events, AlertService alerts, Clock clock,
                        @Value("${ward.check.per-component-timeout:20s}") Duration perComponentTimeout,
                        @Value("${ward.check.retry-delay:5s}") Duration retryDelay) {
        this.cache = cache;
        this.state = state;
        this.checker = checker;
        this.rule = rule;
        this.events = events;
        this.alerts = alerts;
        this.clock = clock;
        this.perComponentTimeout = perComponentTimeout;
        this.retryDelay = retryDelay;
    }

    // The number of projects that ran, or empty if another tick was still running
    public OptionalInt tick() {
        if (!running.tryLock()) {
            return OptionalInt.empty();
        }
        try {
            Instant now = clock.instant();
            long generation = state.generation();
            // saved first: a project saved during the reload below is then still "saved" on the next tick
            Set<UUID> saved = cache.takeSaved();
            List<MonitoredProject> projects = cache.projects();
            List<Run> runs = DueProjects.pick(projects, windowStart(now), now, saved, id -> state.of(id).isPresent());
            previousTick = now;

            runAll(runs, generation, now);
            forgetRunsOfGoneProjects(projects);
            state.clearForgottenUpTo(generation);
            return OptionalInt.of(runs.size());
        } finally {
            running.unlock();
        }
    }

    // Runs one project now (its owner was already checked by ProjectService). NOTHING_TO_CHECK: no component with an
    // address. BUSY: a tick kept running for longer than MANUAL_WAIT.
    public Manual checkNow(UUID projectId) {
        try {
            if (!running.tryLock(MANUAL_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
                return Manual.BUSY;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Manual.BUSY;
        }
        try {
            Optional<MonitoredProject> project = cache.projects().stream()
                    .filter(p -> p.projectId().equals(projectId))
                    .findFirst();
            if (project.isEmpty()) {
                return Manual.NOTHING_TO_CHECK;
            }
            Instant now = clock.instant();
            long generation = state.generation();
            runSafely(new Run(project.get(), RunReason.MANUAL, now), generation, now);
            state.clearForgottenUpTo(generation);
            return Manual.RAN;
        } finally {
            running.unlock();
        }
    }

    // (previous tick, now], at most LONGEST_WINDOW back; the first tick (or a clock that went back) looks 5 min back
    private Instant windowStart(Instant now) {
        Instant previous = previousTick;
        if (previous == null || !previous.isBefore(now)) {
            return now.minus(FIRST_WINDOW);
        }
        Instant longest = now.minus(LONGEST_WINDOW);
        return previous.isBefore(longest) ? longest : previous;
    }

    private void runAll(List<Run> runs, long generation, Instant now) {
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> futures = runs.stream()
                    .<Future<?>>map(run -> executor.submit(() -> runSafely(run, generation, now)))
                    .toList();
            for (Future<?> future : futures) {
                future.get();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Tick interrupted", e);
        } catch (ExecutionException e) {
            // runSafely already catches everything; this is only a safety net
            log.warn("A project run failed unexpectedly: {}", e.getCause().toString());
        }
    }

    // One project that breaks does not stop the others
    private void runSafely(Run run, long generation, Instant now) {
        try {
            runProject(run, generation, now);
        } catch (RuntimeException e) {
            log.warn("The run of project {} failed: {}", run.project().projectId(), e.toString());
        }
    }

    private void runProject(Run run, long generation, Instant now) {
        MonitoredProject project = run.project();
        List<MonitoredComponent> components = project.components();
        List<CheckResult> first = checkInParallel(components);

        // the ones that failed get one more attempt, a little later, all at the same time
        List<MonitoredComponent> failed = new ArrayList<>();
        for (int i = 0; i < components.size(); i++) {
            if (!first.get(i).up()) {
                failed.add(components.get(i));
            }
        }
        List<CheckResult> retries = failed.isEmpty() ? List.of() : retry(failed);

        List<StatusEvent> newEvents = new ArrayList<>();
        List<ReportLine> lines = new ArrayList<>();
        int retryIndex = 0;
        for (int i = 0; i < components.size(); i++) {
            MonitoredComponent component = components.get(i);
            CheckResult r1 = first.get(i);
            CheckResult r2 = r1.up() ? null : retries.get(retryIndex++);
            // removed or with a new url during the tick: this result is no longer valid
            if (state.forgottenSince(component.componentId(), generation)) {
                continue;
            }
            ComponentState current = state.of(component.componentId()).orElse(null);
            if (current == null) {
                try {
                    current = load(component);
                } catch (RuntimeException e) {
                    // without knowing whether the outage was already reported, better not to decide anything now:
                    // the component sits out this run and is loaded again in the next one (the others carry on)
                    log.warn("Could not load the history of component {}: {}", component.componentId(), e.getMessage());
                    continue;
                }
            }
            Outcome outcome = rule.decide(current, r1, r2);
            // check and save together: if the component was forgotten a moment ago, the decision is discarded
            if (!state.saveUnlessForgotten(component.componentId(), outcome.next(), generation)) {
                continue;
            }
            ComponentState next = outcome.next();
            outcome.record().ifPresent(status -> newEvents.add(new StatusEvent(component.componentId(),
                    component.url(), status, status == ComponentStatus.DOWN ? next.downSince() : next.checkedAt(),
                    next.httpStatus(), next.error(), next.latencyMs())));
            lines.add(new ReportLine(component.componentName(), component.url(), next.status(), next.httpStatus(),
                    next.latencyMs(), next.error(), next.downSince(), outcome.change(), outcome.downFor()));
        }
        record(newEvents);
        state.markRun(project.projectId(), now);
        report(run, lines);
    }

    // The report goes out even if recording failed: memory already holds the new status, so skipping the report now
    // would mean never sending it. A report that fails is only logged.
    private void report(Run run, List<ReportLine> lines) {
        MonitoredProject project = run.project();
        if (lines.isEmpty()) {
            return;
        }
        boolean changed = lines.stream().anyMatch(l -> l.change() != Change.NONE);
        if (!ReportPolicy.shouldSend(project.reportMode(), run.reason(), changed)) {
            return;
        }
        try {
            Report report = new Report(project.name(), run.slot(), project.schedule().zone(),
                    alerts.ownerLocale(project.ownerId()), lines);
            alerts.sendReport(project.projectId(), project.ownerId(), report);
        } catch (RuntimeException e) {
            log.warn("The report of project {} was not sent: {}", project.projectId(), e.getMessage());
        }
    }

    private List<CheckResult> retry(List<MonitoredComponent> failed) {
        try {
            Thread.sleep(retryDelay.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return checkInParallel(failed);
    }

    // A deleted project (or one left without urls) leaves the "last check" memory
    private void forgetRunsOfGoneProjects(List<MonitoredProject> projects) {
        Set<UUID> watched = new HashSet<>();
        projects.forEach(p -> watched.add(p.projectId()));
        for (UUID id : state.projectsWithRuns()) {
            if (!watched.contains(id)) {
                state.forgetProject(id);
            }
        }
    }

    // History is secondary: if the database is down, the run carries on (the status is still right in memory)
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
    // down (with the outage already reported)
    private ComponentState load(MonitoredComponent component) {
        return events.findFirstByComponentIdAndUrlOrderByOccurredAtDesc(component.componentId(), component.url())
                .map(e -> ComponentState.initial(e.getStatus(),
                        e.getStatus() == ComponentStatus.DOWN ? e.getOccurredAt() : null))
                .orElseGet(() -> ComponentState.initial(null, null));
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
            throw new IllegalStateException("Check interrupted", e);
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
