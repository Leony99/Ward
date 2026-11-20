package com.leonycosta.ward.check;

import java.time.Instant;

// The result of a check. httpStatus is null when there was no response at all (timed out, unknown host...);
// error explains the reason when the component is down without a clear status code.
public record CheckResult(boolean up, Integer httpStatus, String error, long latencyMs, Instant at) {
}
