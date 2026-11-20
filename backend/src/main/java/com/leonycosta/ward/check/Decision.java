package com.leonycosta.ward.check;

import com.leonycosta.ward.alert.AlertType;

import java.time.Duration;
import java.util.Optional;

// What to do after a check: the new state, whether to alert (DOWN or RECOVERED), whether to record an event in the
// database (only on changes) and, on RECOVERED, how long the component was down.
public record Decision(ComponentState next, Optional<AlertType> alert, Optional<ComponentStatus> record, Duration downFor) {
}
