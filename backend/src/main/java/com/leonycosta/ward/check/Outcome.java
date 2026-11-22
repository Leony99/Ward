package com.leonycosta.ward.check;

import java.time.Duration;
import java.util.Optional;

// The result of one run of a component: the new state, the status to record in the database (only on changes),
// what changed and, when it came back, how long it was down.
public record Outcome(ComponentState next, Optional<ComponentStatus> record, Change change, Duration downFor) {
}
