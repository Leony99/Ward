package com.leonycosta.ward.project;

import java.util.Set;
import java.util.UUID;

// Tells the check cycle that a project changed (created, updated or deleted), after the change was committed.
// The listener reloads the monitored components and forgets the state of components that were removed or got a new
// url (a component with a new url starts from scratch, without inheriting the old url's outage).
public record ProjectChanged(UUID projectId, Set<UUID> removedComponents, Set<UUID> componentsWithNewUrl) {
}
