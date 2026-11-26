package com.leonycosta.ward.check;

import com.leonycosta.ward.project.ReportMode;
import com.leonycosta.ward.project.Schedule;

import java.util.List;
import java.util.UUID;

// A project the tick watches: its schedule, its report mode and its connected providers, in box order.
// Only projects with at least one connected provider become a MonitoredProject.
public record MonitoredProject(UUID projectId, String name, UUID ownerId, Schedule schedule, ReportMode reportMode,
                               List<MonitoredConnection> connections) {

    public MonitoredProject {
        connections = List.copyOf(connections);
    }
}
