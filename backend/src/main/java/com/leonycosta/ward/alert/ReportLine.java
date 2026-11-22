package com.leonycosta.ward.alert;

import com.leonycosta.ward.check.Change;
import com.leonycosta.ward.check.ComponentStatus;

import java.time.Duration;
import java.time.Instant;

// One component in a report: how the run went for it. downSince only when DOWN; downFor only when it CAME_BACK.
public record ReportLine(String component, String url, ComponentStatus status, Integer httpStatus, Long latencyMs,
                         String error, Instant downSince, Change change, Duration downFor) {
}
