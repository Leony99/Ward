package com.leonycosta.ward.project.dto;

import com.leonycosta.ward.project.ReportMode;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

// lastCheckAt: the last run of this project since Ward started (null before it); nextCheckAt: its next slot
// (null when the project has no component with a url, so nothing to check).
public record ProjectResponse(UUID id, String name, String description, List<ComponentResponse> components,
                              ScheduleResponse schedule, ReportMode reportMode, Instant lastCheckAt,
                              Instant nextCheckAt) {
}
