package com.leonycosta.ward.project.dto;

import java.time.Instant;
import java.util.List;

// The whole dashboard: the user's projects and the time of the last check cycle (null until the first cycle).
public record DashboardResponse(Instant lastCheckAt, List<ProjectResponse> projects) {
}
