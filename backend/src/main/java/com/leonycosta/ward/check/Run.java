package com.leonycosta.ward.check;

import com.leonycosta.ward.alert.RunReason;

import java.time.Instant;

// A project that runs on this tick, why, and the time its report shows (the slot, or the tick for SAVED/WARMUP).
public record Run(MonitoredProject project, RunReason reason, Instant slot) {
}
