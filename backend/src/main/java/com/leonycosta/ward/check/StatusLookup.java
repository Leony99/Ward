package com.leonycosta.ward.check;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

// The status the dashboard shows for a component, read from memory (CurrentState), without touching the database.
@Component
public class StatusLookup {

    public record Snapshot(ComponentStatus status, Integer httpStatus, Long latencyMs, String error,
                           Instant checkedAt) {
    }

    private final CurrentState state;

    public StatusLookup(CurrentState state) {
        this.state = state;
    }

    public Snapshot of(UUID componentId, String url) {
        if (url == null) {
            return new Snapshot(ComponentStatus.UNMONITORED, null, null, null, null);
        }
        return state.of(componentId)
                .map(s -> new Snapshot(s.status(), s.httpStatus(), s.latencyMs(), s.error(), s.checkedAt()))
                .orElseGet(() -> new Snapshot(ComponentStatus.CHECKING, null, null, null, null));
    }

    // When the project last ran since Ward started (null before its first run)
    public Instant lastRun(UUID projectId) {
        return state.lastRun(projectId).orElse(null);
    }
}
