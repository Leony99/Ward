package com.leonycosta.ward.project.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

// Create or update a project. The order of the components list is the order of the boxes on the card.
public record ProjectRequest(
        @NotBlank(message = "{validation.project.name}") @Size(max = 60) String name,
        @Size(max = 160) String description,
        @NotNull List<@Valid ComponentRequest> components,
        @NotNull @Valid ScheduleRequest schedule) {
}
