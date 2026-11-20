package com.leonycosta.ward.check;

import com.leonycosta.ward.alert.AlertType;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

// The rule that decides, on every check, the component's status, whether to alert and whether to record an event.
//
//   Good response:
//     - after an alerted outage         → UP, RECOVERED alert (with the downtime), records UP
//     - component that never had events → UP, records UP (its first record)
//     - otherwise                       → UP, nothing to record
//   Failure:
//     - outage already alerted          → DOWN, no alert, nothing recorded (the alert is not repeated)
//     - 1st failure                     → keeps the status and what the screen shows (it may be a blip)
//     - 2nd failure in a row            → DOWN, DOWN alert, records DOWN
//     - 3rd onwards                     → stays DOWN, no new alert
//
// It has no state of its own and does not touch the database: it receives the current state and returns the next one.
// That is why it is tested without Spring.
@Component
public class AlertRule {

    private static final int FAILURES_TO_GO_DOWN = 2;

    public Decision decide(ComponentState current, CheckResult r) {
        return r.up() ? success(current, r) : failure(current, r);
    }

    private static Decision success(ComponentState current, CheckResult r) {
        ComponentState next = new ComponentState(ComponentStatus.UP, r.httpStatus(), null, r.latencyMs(), r.at(),
                0, false, null, true);
        if (current.outageAlerted()) {
            Duration downFor = current.downSince() == null ? null : Duration.between(current.downSince(), r.at());
            return new Decision(next, Optional.of(AlertType.RECOVERED), Optional.of(ComponentStatus.UP), downFor);
        }
        Optional<ComponentStatus> record = current.hasEvent() ? Optional.empty() : Optional.of(ComponentStatus.UP);
        return new Decision(next, Optional.empty(), record, null);
    }

    private static Decision failure(ComponentState current, CheckResult r) {
        int failures = current.consecutiveFailures() + 1;
        // the outage starts at the first failure of the streak
        var downSince = current.consecutiveFailures() == 0 && !current.outageAlerted() ? r.at() : current.downSince();

        if (current.outageAlerted()) {
            ComponentState next = down(r, failures, downSince, current.hasEvent());
            return new Decision(next, Optional.empty(), Optional.empty(), null);
        }
        if (failures < FAILURES_TO_GO_DOWN) {
            // it may still be a blip: the screen keeps the last response, only the time changes
            ComponentState next = new ComponentState(current.status(), current.httpStatus(), current.error(),
                    current.latencyMs(), r.at(), failures, false, downSince, current.hasEvent());
            return new Decision(next, Optional.empty(), Optional.empty(), null);
        }
        ComponentState next = down(r, failures, downSince, true);
        return new Decision(next, Optional.of(AlertType.DOWN), Optional.of(ComponentStatus.DOWN), null);
    }

    private static ComponentState down(CheckResult r, int failures, Instant downSince, boolean hasEvent) {
        return new ComponentState(ComponentStatus.DOWN, r.httpStatus(), r.error(), r.latencyMs(), r.at(),
                failures, true, downSince, hasEvent);
    }
}
