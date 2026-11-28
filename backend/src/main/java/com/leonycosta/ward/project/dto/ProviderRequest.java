package com.leonycosta.ward.project.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;

// A provider in a project request: its key and, for providers that need one, its key (credentials) when it is new or
// replaced (null = keep the stored key). resources: for providers that choose resources, the ones ticked by product
// key (null = keep the stored choice). Limits: a key of at most 20,000 characters; at most 200 products with at most 500
// resources each, of at most 300 characters.
public record ProviderRequest(@NotBlank @Size(max = 64) String provider, @Size(max = 20_000) String credentials,
                              @Size(max = 200) Map<@NotNull @Size(max = 64) String,
                                      @NotNull @Size(max = 500) List<@NotNull @Size(max = 300) String>> resources) {

    public ProviderRequest(String provider, String credentials) {
        this(provider, credentials, null);
    }

    // never print the key, even by accident
    @Override
    public String toString() {
        return "ProviderRequest[" + provider + "]";
    }
}
