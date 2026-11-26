package com.leonycosta.ward.project;

import java.util.Set;
import java.util.UUID;

// A project was created, edited or deleted. The check cycle reloads its list and forgets the products that left
// (a provider was removed from the project, or the project was deleted).
public record ProjectChanged(UUID projectId, Set<UUID> removedProducts) {
}
