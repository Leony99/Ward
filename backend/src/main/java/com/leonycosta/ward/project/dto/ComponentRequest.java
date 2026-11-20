package com.leonycosta.ward.project.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

// A component sent by the screen. Null id = new component; empty or null url = unmonitored.
public record ComponentRequest(
        UUID id,
        @NotBlank(message = "{validation.component.name}") @Size(max = 60) String name,
        @Size(max = 60) String providerLabel,
        @Size(max = 500) String url) {
}
