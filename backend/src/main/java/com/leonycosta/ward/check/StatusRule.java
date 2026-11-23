package com.leonycosta.ward.check;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

// The rule that decides, on every run, a component's status, what changed and whether to record an event.
//
//   first attempt up                  → UP
//   first fails, the retry is up      → UP (it was a blip: nothing is reported)
//   both fail                         → DOWN
//
//   UP after a recorded DOWN          → CAME_BACK, records UP (with the downtime)
//   DOWN after UP, or first record    → WENT_DOWN, records DOWN
//   UP with no event yet              → records UP, no change (a new component that is up is not news)
//   same status as the last record    → nothing
//
// It has no state of its own and does not touch the database: it receives the current state and returns the next one.
@Component
public class StatusRule {

    // retry: null when the first attempt was up
    public Outcome decide(ComponentState current, CheckResult first, CheckResult retry) {
        CheckResult last = retry == null ? first : retry;
        return last.up() ? up(current, last) : down(current, first, last);
    }

    private static Outcome up(ComponentState current, CheckResult r) {
        ComponentState next = new ComponentState(ComponentStatus.UP, r.httpStatus(), null, r.latencyMs(), r.at(),
                null, ComponentStatus.UP);
        if (current.lastRecorded() == ComponentStatus.DOWN) {
            Duration downFor = current.downSince() == null ? null : Duration.between(current.downSince(), r.at());
            return new Outcome(next, Optional.of(ComponentStatus.UP), Change.CAME_BACK, downFor);
        }
        Optional<ComponentStatus> record = current.lastRecorded() == null
                ? Optional.of(ComponentStatus.UP)
                : Optional.empty();
        return new Outcome(next, record, Change.NONE, null);
    }

    private static Outcome down(ComponentState current, CheckResult first, CheckResult last) {
        if (current.lastRecorded() == ComponentStatus.DOWN) {
            var downSince = current.downSince() == null ? first.at() : current.downSince();
            return new Outcome(downState(last, downSince), Optional.empty(), Change.NONE, null);
        }
        return new Outcome(downState(last, first.at()), Optional.of(ComponentStatus.DOWN), Change.WENT_DOWN, null);
    }

    private static ComponentState downState(CheckResult r, Instant downSince) {
        return new ComponentState(ComponentStatus.DOWN, r.httpStatus(), r.error(), r.latencyMs(), r.at(), downSince,
                ComponentStatus.DOWN);
    }
}
