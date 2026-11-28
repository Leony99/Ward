package com.leonycosta.ward.check;

import com.leonycosta.ward.alert.AlertService;
import com.leonycosta.ward.alert.Report;
import com.leonycosta.ward.alert.ReportLine;
import com.leonycosta.ward.alert.ReportPolicy;
import com.leonycosta.ward.alert.RunReason;
import com.leonycosta.ward.alert.UnreachableLine;
import com.leonycosta.ward.crypto.Contexts;
import com.leonycosta.ward.crypto.Encryptor;
import com.leonycosta.ward.provider.Detail;
import com.leonycosta.ward.provider.Inspection;
import com.leonycosta.ward.provider.ProductReport;
import com.leonycosta.ward.provider.Provider;
import com.leonycosta.ward.provider.ProviderConnection;
import com.leonycosta.ward.provider.ProviderRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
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
//   1. takes the monitored projects (MonitoredProjectCache, without hitting the database on every tick) and picks
//      the due ones (DueProjects): a slot between the previous tick and now, just saved, or warming up after a start;
//   2. runs them all at the same time, each in a virtual thread; inside a project, every connected provider is
//      inspected at the same time (discover + status), and the ones that failed or reported a product down are
//      inspected once more after ward.check.retry-delay;
//   3. keeps the stored products in line with what each provider reported (ProductSync: writes only on a change),
//      applies the StatusRule per product, keeps the new state in memory and records ONLY the changes;
//   4. sends one report per project, if the ReportPolicy says so.
//
// A product not yet in memory (Ward just started) first reads its last event from the database, to know whether
// its outage was already reported. If a tick is still running when another one arrives, the second is ignored.
//
// "Check now" (checkNow, the card's button) runs one project right away, under the same lock as the tick: it waits
// for a running tick to finish, and a tick that arrives meanwhile waits for it too (MANUAL_WAIT at most), so a stream
// of "check now" cannot keep the scheduled checks away (RateLimiter also limits it per person). One run at a time keeps the "forgotten" bookkeeping of CurrentState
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

    // One inspection of a provider: what it found, or why it could not be read
    private record Attempt(Inspection inspection, Detail failure) {

        boolean failed() {
            return failure != null;
        }

        boolean anyDown() {
            return inspection != null && inspection.products().stream().anyMatch(p -> p.status().down());
        }
    }

    private final MonitoredProjectCache cache;
    private final CurrentState state;
    private final ProviderRegistry registry;
    private final ProductSync sync;
    private final StatusRule rule;
    private final StatusEventRepository events;
    private final AlertService alerts;
    private final Encryptor encryptor;
    private final Clock clock;
    private final ReentrantLock running = new ReentrantLock();
    // whether the lock is held by a "check now" (a tick then waits for it; a tick held by a tick is ignored)
    private volatile boolean manualRunning;
    // ceiling for each provider's inspection, so a provider that hangs does not hold the others
    private final Duration perProviderTimeout;
    private final Duration retryDelay;
    private volatile Instant previousTick;

    public CheckService(MonitoredProjectCache cache, CurrentState state, ProviderRegistry registry, ProductSync sync,
                        StatusRule rule, StatusEventRepository events, AlertService alerts, Encryptor encryptor,
                        Clock clock,
                        @Value("${ward.check.per-provider-timeout:20s}") Duration perProviderTimeout,
                        @Value("${ward.check.retry-delay:5s}") Duration retryDelay) {
        this.cache = cache;
        this.state = state;
        this.registry = registry;
        this.sync = sync;
        this.rule = rule;
        this.events = events;
        this.alerts = alerts;
        this.encryptor = encryptor;
        this.clock = clock;
        this.perProviderTimeout = perProviderTimeout;
        this.retryDelay = retryDelay;
    }

    // The number of projects that ran, or empty if another tick was still running
    public OptionalInt tick() {
        if (!running.tryLock() && !(manualRunning && waitForTheLock())) {
            return OptionalInt.empty();
        }
        try {
            Instant now = clock.instant();
            long generation = state.generation();
            // saved first: a project saved during the reload below is then still "saved" on the next tick
            Set<UUID> saved = cache.takeSaved();
            List<MonitoredProject> projects = cache.projects();
            List<Run> runs = DueProjects.pick(projects, windowStart(now), now, saved, id -> state.lastRun(id).isPresent());
            previousTick = now;

            runAll(runs, generation, now);
            forgetRunsOfGoneProjects(projects);
            state.clearForgottenUpTo(generation);
            return OptionalInt.of(runs.size());
        } finally {
            running.unlock();
        }
    }

    // Runs one project now (its owner was already checked by ProjectService). NOTHING_TO_CHECK: no connected provider
    // Ward has. BUSY: a tick kept running for longer than MANUAL_WAIT.
    public Manual checkNow(UUID projectId) {
        try {
            if (!running.tryLock(MANUAL_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
                return Manual.BUSY;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Manual.BUSY;
        }
        manualRunning = true;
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
            manualRunning = false;
            running.unlock();
        }
    }

    private boolean waitForTheLock() {
        try {
            return running.tryLock(MANUAL_WAIT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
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
        List<MonitoredConnection> connections = project.connections();
        List<Attempt> first = inspectAll(project, connections);

        // the ones that failed or reported a product down get one more attempt, a little later, all at the same time
        List<MonitoredConnection> again = new ArrayList<>();
        for (int i = 0; i < connections.size(); i++) {
            if (first.get(i).failed() || first.get(i).anyDown()) {
                again.add(connections.get(i));
            }
        }
        List<Attempt> retries = again.isEmpty() ? List.of() : retry(project, again);

        List<StatusEvent> newEvents = new ArrayList<>();
        List<ReportLine> lines = new ArrayList<>();
        List<UnreachableLine> unreachable = new ArrayList<>();
        int retryIndex = 0;
        for (int i = 0; i < connections.size(); i++) {
            MonitoredConnection connection = connections.get(i);
            Attempt a1 = first.get(i);
            Attempt a2 = again.contains(connection) ? retries.get(retryIndex++) : null;
            Attempt last = a2 == null ? a1 : a2;
            if (last.failed()) {
                log.warn("Provider {} of project {} could not be read: {}", connection.provider(),
                        project.projectId(), last.failure().args());
                // reported once when it starts; its products keep their last status
                boolean started = state.markUnreachable(connection.connectionId(), last.failure());
                unreachable.add(new UnreachableLine(connection.providerName(), last.failure(),
                        started ? Change.WENT_DOWN : Change.NONE));
                continue;
            }
            if (state.clearUnreachable(connection.connectionId())) {
                unreachable.add(new UnreachableLine(connection.providerName(), null, Change.CAME_BACK));
            }
            Optional<ProductSync.Synced> synced = sync.sync(connection, last.inspection());
            if (synced.isEmpty()) {
                continue;  // the provider left the project during the run
            }
            if (synced.get().changed()) {
                cache.markStale();
                state.forget(synced.get().removed());
            }
            state.markInspected(connection.connectionId(), now);

            // the first answer only matters when the retry also answered (the second answer wins)
            Map<String, ProductReport> firstAnswers = new HashMap<>();
            if (a2 != null && !a1.failed()) {
                ProductSync.distinct(a1.inspection()).forEach(p -> firstAnswers.put(p.product(), p));
            }
            for (ProductReport report : ProductSync.distinct(last.inspection())) {
                UUID productId = synced.get().productIds().get(report.product());
                if (productId == null || state.forgottenSince(productId, generation)) {
                    continue;
                }
                ProductReport firstReport = firstAnswers.getOrDefault(report.product(), report);
                ProductReport retryReport = firstAnswers.containsKey(report.product()) ? report : null;
                decide(productId, connection, firstReport, retryReport, generation, newEvents, lines);
            }
        }
        record(newEvents);
        state.markRun(project.projectId(), now);
        report(run, lines, unreachable);
    }

    private void decide(UUID productId, MonitoredConnection connection, ProductReport first, ProductReport retry,
                        long generation, List<StatusEvent> newEvents, List<ReportLine> lines) {
        ProductState current = state.of(productId).orElse(null);
        if (current == null) {
            try {
                current = load(productId);
            } catch (RuntimeException e) {
                // without knowing whether the outage was already reported, better not to decide anything now:
                // the product sits out this run and is loaded again in the next one (the others carry on)
                log.warn("Could not load the history of product {}: {}", productId, e.getMessage());
                return;
            }
        }
        Outcome outcome = rule.decide(current, first, retry, clock.instant());
        // check and save together: if the product was forgotten a moment ago, the decision is discarded
        if (!state.saveUnlessForgotten(productId, outcome.next(), generation)) {
            return;
        }
        ProductState next = outcome.next();
        outcome.record().ifPresent(status -> newEvents.add(new StatusEvent(productId, status,
                status.down() ? next.downSince() : next.checkedAt(), next.detail())));
        lines.add(new ReportLine(first.name(), connection.providerName(), next.status(), next.detail(),
                next.downSince(), outcome.change(), outcome.downFor()));
    }

    // The report goes out even if recording failed: memory already holds the new status, so skipping the report now
    // would mean never sending it. A report that fails is only logged.
    private void report(Run run, List<ReportLine> lines, List<UnreachableLine> unreachable) {
        MonitoredProject project = run.project();
        if (lines.isEmpty() && unreachable.isEmpty()) {
            return;
        }
        boolean changed = lines.stream().anyMatch(l -> l.change() != Change.NONE)
                || unreachable.stream().anyMatch(u -> u.change() != Change.NONE);
        if (!ReportPolicy.shouldSend(project.reportMode(), run.reason(), changed)) {
            return;
        }
        try {
            Report report = new Report(project.name(), run.slot(), project.schedule().zone(),
                    alerts.ownerLocale(project.ownerId()), lines, unreachable);
            alerts.sendReport(project.projectId(), project.ownerId(), report);
        } catch (RuntimeException e) {
            log.warn("The report of project {} was not sent: {}", project.projectId(), e.getMessage());
        }
    }

    private List<Attempt> retry(MonitoredProject project, List<MonitoredConnection> connections) {
        try {
            Thread.sleep(retryDelay.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return inspectAll(project, connections);
    }

    // A deleted project (or one left without providers) leaves the "last check" memory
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

    // First time the product shows up since Ward started: its last event tells whether it was down (with the outage
    // already reported)
    private ProductState load(UUID productId) {
        return events.findFirstByProductIdOrderByOccurredAtDesc(productId)
                .map(e -> ProductState.initial(e.getStatus(), e.getStatus().down() ? e.getOccurredAt() : null))
                .orElseGet(() -> ProductState.initial(null, null));
    }

    // Every connection at the same time, each with its own ceiling
    private List<Attempt> inspectAll(MonitoredProject project, List<MonitoredConnection> connections) {
        List<Callable<Attempt>> tasks = connections.stream()
                .<Callable<Attempt>>map(c -> () -> inspectOne(project, c))
                .toList();
        List<Attempt> results = new ArrayList<>(connections.size());
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Attempt>> futures =
                    executor.invokeAll(tasks, perProviderTimeout.toMillis(), TimeUnit.MILLISECONDS);
            for (Future<Attempt> future : futures) {
                results.add(result(future));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Check interrupted", e);
        }
        return results;
    }

    // A provider that throws (an API error, no access, a bug) = a failed attempt of that provider only
    private Attempt inspectOne(MonitoredProject project, MonitoredConnection connection) {
        Optional<Provider> provider = registry.find(connection.provider());
        if (provider.isEmpty()) {
            return new Attempt(null, Detail.of("detail.provider-error", "provider not available"));
        }
        try {
            String credentials = connection.credentials() == null ? null
                    : encryptor.decrypt(connection.credentials(), Contexts.providerKey(project.ownerId(), connection.provider()));
            Inspection inspection = provider.get().inspect(new ProviderConnection(connection.connectionId(),
                    project.projectId(), connection.provider(), credentials, connection.resources()));
            return new Attempt(inspection == null ? new Inspection(List.of()) : inspection, null);
        } catch (RuntimeException e) {
            return new Attempt(null, Detail.of("detail.provider-error", String.valueOf(e.getMessage())));
        }
    }

    // Cancelled = it waited until the ceiling (invokeAll cancels whoever goes past it)
    private Attempt result(Future<Attempt> future) {
        try {
            return future.get();
        } catch (CancellationException e) {
            return new Attempt(null, Detail.of("detail.timed-out"));
        } catch (ExecutionException e) {
            log.warn("Inspection failed unexpectedly: {}", e.getCause().toString());
            return new Attempt(null, Detail.of("detail.provider-error", e.getCause().toString()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Attempt(null, Detail.of("detail.provider-error", "interrupted"));
        }
    }
}
