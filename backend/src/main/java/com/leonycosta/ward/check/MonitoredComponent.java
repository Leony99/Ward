package com.leonycosta.ward.check;

import java.util.UUID;

// A component with a url, ready for the check cycle, with what an alert needs to know about it.
public record MonitoredComponent(UUID componentId, String componentName, String url, UUID projectId, String projectName,
                                 UUID ownerId) {
}
