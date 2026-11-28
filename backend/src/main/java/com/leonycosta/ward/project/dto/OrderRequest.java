package com.leonycosta.ward.project.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

// PUT /api/projects/order: every project of the user, in the new order of the cards (after a drag).
public record OrderRequest(@NotNull @Size(max = 1000) List<@NotNull UUID> ids) {
}
