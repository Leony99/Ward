package com.leonycosta.ward.check;

import com.leonycosta.ward.alert.RunReason;

import java.time.Instant;

// A project that runs now, why, and the time its report shows (the slot, or the moment it ran for SAVED, WARMUP and
// MANUAL).
public record Run(MonitoredProject project, RunReason reason, Instant slot) {
}
