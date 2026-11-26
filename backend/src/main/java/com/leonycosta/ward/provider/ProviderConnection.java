package com.leonycosta.ward.provider;

import java.util.UUID;

// One provider connected to one project (a box on the map). credentials: the key, decrypted, for providers that need
// one (null otherwise). It only lives in memory for the length of a run and is never logged.
public record ProviderConnection(UUID connectionId, UUID projectId, String provider, String credentials) {

    // never print the key, even by accident
    @Override
    public String toString() {
        return "ProviderConnection[" + connectionId + ", " + provider + "]";
    }
}
