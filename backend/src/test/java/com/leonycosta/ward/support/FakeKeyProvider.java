package com.leonycosta.ward.support;

import com.leonycosta.ward.provider.ConnectionForm;
import com.leonycosta.ward.provider.Detail;
import com.leonycosta.ward.provider.Inspection;
import com.leonycosta.ward.provider.Provider;
import com.leonycosta.ward.provider.ProviderConnection;
import com.leonycosta.ward.provider.Validation;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// A test provider that needs a key: "good" is accepted (account "acct"), anything else is refused. It remembers the
// credentials each project's connection handed to it, so a test can check what Ward decrypted.
public class FakeKeyProvider implements Provider {

    private final Map<UUID, String> received = new ConcurrentHashMap<>();

    @Override
    public String key() {
        return "fake-key";
    }

    @Override
    public String name() {
        return "Keyed Cloud";
    }

    @Override
    public ConnectionForm connectionForm() {
        return ConnectionForm.READ_ONLY_KEY;
    }

    @Override
    public Validation validate(String credentials) {
        return "good".equals(credentials)
                ? Validation.ok("acct")
                : new Validation(null, List.of(Detail.of("key.invalid")));
    }

    @Override
    public Inspection inspect(ProviderConnection connection) {
        received.put(connection.projectId(), String.valueOf(connection.credentials()));
        return new Inspection(List.of());
    }

    public String received(UUID projectId) {
        return received.get(projectId);
    }
}
