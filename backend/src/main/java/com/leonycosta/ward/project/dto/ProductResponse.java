package com.leonycosta.ward.project.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

// A row in a provider's box. status: UP, DOWN, SLEEPING, PRESENT or CHECKING (no status yet since Ward started).
public record ProductResponse(UUID id, String product, String name, List<String> resources, String status,
                              DetailResponse detail, Instant checkedAt) {
}
