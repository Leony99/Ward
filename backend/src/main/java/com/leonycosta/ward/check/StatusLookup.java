package com.leonycosta.ward.check;

import com.leonycosta.ward.provider.Detail;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

// What the dashboard shows for products and boxes, read from memory (CurrentState), without touching the database.
@Component
public class StatusLookup {

    // status: UP, DOWN, SLEEPING, PRESENT, or CHECKING before the product's first status since Ward started
    public record Snapshot(String status, Detail detail, Instant checkedAt) {
    }

    private final CurrentState state;

    public StatusLookup(CurrentState state) {
        this.state = state;
    }

    public Snapshot product(UUID productId) {
        return state.of(productId)
                .filter(s -> s.status() != null)
                .map(s -> new Snapshot(s.status().name(), s.detail(), s.checkedAt()))
                .orElseGet(() -> new Snapshot("CHECKING", null, null));
    }

    // When the provider was last read since Ward started (null before it)
    public Instant inspectedAt(UUID connectionId) {
        return state.inspectedAt(connectionId).orElse(null);
    }

    // Why the provider could not be read on its last run (null = it was read)
    public Detail unreachable(UUID connectionId) {
        return state.unreachable(connectionId).orElse(null);
    }

    // When the project last ran since Ward started (null before its first run)
    public Instant lastRun(UUID projectId) {
        return state.lastRun(projectId).orElse(null);
    }
}
