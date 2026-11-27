package com.leonycosta.ward.project.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.List;
import java.util.Map;

// A provider in a project request: its key and, for providers that need one, its key (credentials) when it is new or
// replaced (null = keep the stored key). resources: for providers that choose resources, the ones ticked by product
// key (null = keep the stored choice).
public record ProviderRequest(@NotBlank String provider, String credentials, Map<String, List<String>> resources) {

    public ProviderRequest(String provider, String credentials) {
        this(provider, credentials, null);
    }

    // never print the key, even by accident
    @Override
    public String toString() {
        return "ProviderRequest[" + provider + "]";
    }
}
