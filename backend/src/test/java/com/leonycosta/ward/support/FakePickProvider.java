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

// A test provider whose key reaches more than the project (like a Cloudflare account): the person ticks which
// resources the project uses. "good" is accepted and its account has sites a, b and files x. It remembers the chosen
// resources each project's connection handed to it.
public class FakePickProvider implements Provider {

    public static final Map<String, List<String>> ACCOUNT = Map.of("sites", List.of("a", "b"), "files", List.of("x"));

    private final Map<UUID, Map<String, List<String>>> received = new ConcurrentHashMap<>();

    @Override
    public String key() {
        return "fake-pick";
    }

    @Override
    public String name() {
        return "Picked Cloud";
    }

    @Override
    public ConnectionForm connectionForm() {
        return ConnectionForm.READ_ONLY_KEY;
    }

    @Override
    public boolean choosesResources() {
        return true;
    }

    @Override
    public Validation validate(String credentials) {
        return "good".equals(credentials)
                ? Validation.ok("pick-acct").withResources(ACCOUNT)
                : Validation.problem(Detail.of("key.invalid"));
    }

    @Override
    public Map<String, List<String>> resources(String credentials) {
        return "good".equals(credentials) ? ACCOUNT : Map.of();
    }

    @Override
    public Inspection inspect(ProviderConnection connection) {
        received.put(connection.projectId(), connection.resources());
        return new Inspection(List.of());
    }

    public Map<String, List<String>> received(UUID projectId) {
        return received.get(projectId);
    }
}
