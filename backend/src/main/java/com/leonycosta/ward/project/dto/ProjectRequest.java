package com.leonycosta.ward.project.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

// Create or update a project. providers: the connected providers, in box order (see ProviderRequest).
public record ProjectRequest(
        @NotBlank(message = "{validation.project.name}") @Size(max = 60) String name,
        @Size(max = 160) String description,
        @NotNull @Size(max = 20) List<@NotNull @Valid ProviderRequest> providers,
        @NotNull @Valid ScheduleRequest schedule) {
}
