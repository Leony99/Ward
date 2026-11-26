package com.leonycosta.ward.project.dto;

import jakarta.validation.constraints.NotBlank;

// A provider in a project request: its key and, for providers that need one, its key (credentials) when it is new or
// replaced. null credentials = keep the stored key.
public record ProviderRequest(@NotBlank String provider, String credentials) {

    // never print the key, even by accident
    @Override
    public String toString() {
        return "ProviderRequest[" + provider + "]";
    }
}
