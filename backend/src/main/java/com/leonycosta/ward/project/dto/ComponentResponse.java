package com.leonycosta.ward.project.dto;

import com.leonycosta.ward.check.ComponentStatus;

import java.time.Instant;
import java.util.UUID;

// A component on the dashboard, with its current status. httpStatus, latencyMs, error and checkedAt come from the
// last check.
public record ComponentResponse(UUID id, String name, String providerLabel, String url, int position,
                                ComponentStatus status, Integer httpStatus, Long latencyMs, String error,
                                Instant checkedAt) {
}
