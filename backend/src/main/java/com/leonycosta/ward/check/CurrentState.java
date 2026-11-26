package com.leonycosta.ward.check;

import com.leonycosta.ward.provider.Detail;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

// The current status of each product, in memory. It lives here (and not in the database) so a tick does not need
// to read or write the database every 5 minutes: that lets Ward's Neon sleep. That is why Ward's Cloud Run runs with
// at most 1 instance (two would have different memories).
//
// After a restart, memory starts empty: CheckService reloads from the database only what it needs (the last event).
@Component
public class CurrentState {

    private final Map<UUID, ProductState> states = new ConcurrentHashMap<>();
    // every "forget" gets an increasing number; a cycle that started before it discards those products' results
    private final AtomicLong generation = new AtomicLong();
    private final Map<UUID, Long> forgotten = new ConcurrentHashMap<>();
    // when each project last ran (shown on its card as "last check")
    private final Map<UUID, Instant> lastRuns = new ConcurrentHashMap<>();
    // when each connected provider was last read successfully (a box before it shows "checking…")
    private final Map<UUID, Instant> inspected = new ConcurrentHashMap<>();
    // the connected providers that could not be read on their last run, and why
    private final Map<UUID, Detail> unreachable = new ConcurrentHashMap<>();

    public Optional<ProductState> of(UUID productId) {
        return Optional.ofNullable(states.get(productId));
    }

    // The product left its provider (or the provider left the project): its state starts from scratch.
    // synchronized together with saveUnlessForgotten: they never run at the same time, so the cycle cannot save a
    // product's state at the exact moment it is being forgotten.
    public synchronized void forget(Collection<UUID> products) {
        long g = generation.incrementAndGet();
        for (UUID id : products) {
            states.remove(id);
            forgotten.put(id, g);
        }
    }

    // Saves the state of a product checked by a cycle that started at "generation", only if it was not forgotten
    // since then. Returns whether it saved.
    public synchronized boolean saveUnlessForgotten(UUID productId, ProductState state, long generation) {
        if (forgottenSince(productId, generation)) {
            return false;
        }
        states.put(productId, state);
        return true;
    }

    public long generation() {
        return generation.get();
    }

    // Was the product forgotten after "generation"? (e.g. its provider was removed in the middle of a cycle)
    public boolean forgottenSince(UUID productId, long generation) {
        return forgotten.getOrDefault(productId, 0L) > generation;
    }

    // At the end of a cycle that started at "generation": what was forgotten up to then is useless to any future cycle
    // (they start later), so it leaves memory. What was forgotten during the cycle stays for the next one.
    void clearForgottenUpTo(long generation) {
        forgotten.values().removeIf(g -> g <= generation);
    }

    int forgottenCount() {
        return forgotten.size();
    }

    public void markRun(UUID projectId, Instant at) {
        lastRuns.put(projectId, at);
    }

    public Optional<Instant> lastRun(UUID projectId) {
        return Optional.ofNullable(lastRuns.get(projectId));
    }

    public Set<UUID> projectsWithRuns() {
        return Set.copyOf(lastRuns.keySet());
    }

    // The project was deleted (or has nothing to check any more): its last run leaves memory
    public void forgetProject(UUID projectId) {
        lastRuns.remove(projectId);
    }

    public void markInspected(UUID connectionId, Instant at) {
        inspected.put(connectionId, at);
    }

    public Optional<Instant> inspectedAt(UUID connectionId) {
        return Optional.ofNullable(inspected.get(connectionId));
    }

    public Optional<Detail> unreachable(UUID connectionId) {
        return Optional.ofNullable(unreachable.get(connectionId));
    }

    // Returns whether it was reachable before (so this is the start of the problem)
    public boolean markUnreachable(UUID connectionId, Detail error) {
        return unreachable.put(connectionId, error) == null;
    }

    // Returns whether it was unreachable before (so it can be read again)
    public boolean clearUnreachable(UUID connectionId) {
        return unreachable.remove(connectionId) != null;
    }
}
