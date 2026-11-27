package com.leonycosta.ward.project.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

// A row in a provider's box. status: UP, WARNING, DOWN or CHECKING (no status yet since Ward started). background:
// the app does not depend on it (what the provider creates by itself); never DOWN.
public record ProductResponse(UUID id, String product, String name, List<String> resources, String status,
                              DetailResponse detail, Instant checkedAt, boolean background) {
}
