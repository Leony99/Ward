package com.leonycosta.ward.check;

import java.time.Instant;

// The current state of a component, kept in memory (CurrentState) between one run and the next.
//
//   status, httpStatus, error, latencyMs, checkedAt: what the dashboard shows
//   downSince:    when the outage started (the first failed attempt); used to tell how long it was down
//   lastRecorded: the last status written to the database (UP or DOWN); null = no event yet
public record ComponentState(ComponentStatus status, Integer httpStatus, String error, Long latencyMs, Instant checkedAt,
                             Instant downSince, ComponentStatus lastRecorded) {

    // Before the first run since Ward started. Both values come from the last recorded event: if it was DOWN, the
    // "went down" report already went out and must not go out again.
    public static ComponentState initial(ComponentStatus lastRecorded, Instant downSince) {
        return new ComponentState(ComponentStatus.CHECKING, null, null, null, null, downSince, lastRecorded);
    }
}
