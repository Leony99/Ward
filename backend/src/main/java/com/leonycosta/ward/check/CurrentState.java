package com.leonycosta.ward.check;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

// The current status of each component, in memory. It lives here (and not in the database) so the check cycle does
// not need to read or write the database every minute: that lets Ward's Neon sleep. That is why Ward's Cloud Run
// runs with at most 1 instance (two would have different memories).
//
// After a restart, memory starts empty: CheckService reloads from the database only what it needs (the last event).
@Component
public class CurrentState {

    private final Map<UUID, ComponentState> states = new ConcurrentHashMap<>();
    // every "forget" gets an increasing number; a cycle that started before it discards those components' results
    private final AtomicLong generation = new AtomicLong();
    private final Map<UUID, Long> forgotten = new ConcurrentHashMap<>();
    private volatile Instant lastCheckAt;

    public Optional<ComponentState> of(UUID componentId) {
        return Optional.ofNullable(states.get(componentId));
    }

    // The component left the project or got a new url: its state starts from scratch.
    // synchronized together with saveUnlessForgotten: they never run at the same time, so the cycle cannot save a
    // component's state at the exact moment it is being forgotten.
    public synchronized void forget(Collection<UUID> components) {
        long g = generation.incrementAndGet();
        for (UUID id : components) {
            states.remove(id);
            forgotten.put(id, g);
        }
    }

    // Saves the state of a component checked by a cycle that started at "generation", only if it was not forgotten
    // since then (removed or with a new url). Returns whether it saved.
    public synchronized boolean saveUnlessForgotten(UUID componentId, ComponentState state, long generation) {
        if (forgottenSince(componentId, generation)) {
            return false;
        }
        states.put(componentId, state);
        return true;
    }

    public long generation() {
        return generation.get();
    }

    // Was the component forgotten after "generation"? (e.g. removed in the middle of a cycle)
    public boolean forgottenSince(UUID componentId, long generation) {
        return forgotten.getOrDefault(componentId, 0L) > generation;
    }

    // At the end of a cycle that started at "generation": what was forgotten up to then is useless to any future cycle
    // (they start later), so it leaves memory. What was forgotten during the cycle stays for the next one.
    void clearForgottenUpTo(long generation) {
        forgotten.values().removeIf(g -> g <= generation);
    }

    int forgottenCount() {
        return forgotten.size();
    }

    public Instant lastCheckAt() {
        return lastCheckAt;
    }

    void markCheck(Instant at) {
        this.lastCheckAt = at;
    }
}
