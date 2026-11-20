package com.leonycosta.ward.project.dto;

import java.util.List;
import java.util.UUID;

public record ProjectResponse(UUID id, String name, String description, List<ComponentResponse> components) {
}
