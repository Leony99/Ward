package com.leonycosta.ward.project.dto;

import java.util.List;

// The whole dashboard: the user's projects (each one with its own last and next check).
public record DashboardResponse(List<ProjectResponse> projects) {
}
