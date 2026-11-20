package com.leonycosta.ward.check;

import java.time.Instant;

// The current state of a component, kept in memory (CurrentState) between one check cycle and the next.
//
//   status, httpStatus, error, latencyMs, checkedAt: what the dashboard shows
//   consecutiveFailures: how many checks in a row failed (2 = down)
//   outageAlerted:       the outage was already alerted (and it has not recovered yet)
//   downSince:           when the outage started (the first failure); used to tell how long it was down
//   hasEvent:            there is already some event for this component in the database
public record ComponentState(ComponentStatus status, Integer httpStatus, String error, Long latencyMs, Instant checkedAt,
                             int consecutiveFailures, boolean outageAlerted, Instant downSince, boolean hasEvent) {

    // Before the first check since Ward started. The three values come from the last recorded event:
    // if it was DOWN, the outage was already alerted and must not be alerted again.
    public static ComponentState initial(boolean outageAlerted, Instant downSince, boolean hasEvent) {
        return new ComponentState(ComponentStatus.CHECKING, null, null, null, null, 0, outageAlerted, downSince, hasEvent);
    }
}
