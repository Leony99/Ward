package com.leonycosta.ward.provider;

import java.util.List;
import java.util.Map;
import java.util.UUID;

// One provider connected to one project (a box on the map). credentials: the key, decrypted, for providers that need
// one (null otherwise). It only lives in memory for the length of a run and is never logged. resources: for providers
// that choose resources, the ones ticked for this project by product key (empty otherwise).
public record ProviderConnection(UUID connectionId, UUID projectId, String provider, String credentials,
                                 Map<String, List<String>> resources) {

    public ProviderConnection {
        resources = resources == null ? Map.of() : Map.copyOf(resources);
    }

    public ProviderConnection(UUID connectionId, UUID projectId, String provider, String credentials) {
        this(connectionId, projectId, provider, credentials, Map.of());
    }

    // never print the key, even by accident
    @Override
    public String toString() {
        return "ProviderConnection[" + connectionId + ", " + provider + "]";
    }
}
