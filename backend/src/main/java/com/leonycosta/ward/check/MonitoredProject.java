package com.leonycosta.ward.check;

import com.leonycosta.ward.project.ReportMode;
import com.leonycosta.ward.project.Schedule;

import java.util.List;
import java.util.UUID;

// A project the tick watches: its schedule, its report mode and its components with a url, in box order.
// Only projects with at least one component with a url become a MonitoredProject.
public record MonitoredProject(UUID projectId, String name, UUID ownerId, Schedule schedule, ReportMode reportMode,
                               List<MonitoredComponent> components) {

    public MonitoredProject {
        components = List.copyOf(components);
    }
}
