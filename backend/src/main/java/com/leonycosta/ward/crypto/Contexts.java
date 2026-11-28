package com.leonycosta.ward.crypto;

import java.util.UUID;

// The places Ward's secrets are tied to (Encryptor's contexts), in one spot so every reader and writer agrees.
public final class Contexts {

    private Contexts() {
    }

    // a provider's key: its owner and the provider (a project's id does not exist yet while it is being created)
    public static String providerKey(UUID ownerId, String provider) {
        return Encryptor.context("provider-key", ownerId, provider);
    }

    // an alert channel's target: its project and its type (EMAIL, DISCORD…)
    public static String channel(UUID projectId, String type) {
        return Encryptor.context("channel", projectId, type);
    }
}
