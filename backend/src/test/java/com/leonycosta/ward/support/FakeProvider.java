package com.leonycosta.ward.support;

import com.leonycosta.ward.provider.Inspection;
import com.leonycosta.ward.provider.Provider;
import com.leonycosta.ward.provider.ProviderConnection;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

// A provider that exists only in the tests: each test says what it answers for each project (products, statuses,
// an exception, a slow answer). Without an answer, it finds no products.
public class FakeProvider implements Provider {

    private final String key;
    private final String name;
    private final Map<UUID, Supplier<Inspection>> answers = new ConcurrentHashMap<>();

    public FakeProvider(String key, String name) {
        this.key = key;
        this.name = name;
    }

    @Override
    public String key() {
        return key;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public Inspection inspect(ProviderConnection connection) {
        return answers.getOrDefault(connection.projectId(), () -> new Inspection(List.of())).get();
    }

    public void answer(UUID projectId, Supplier<Inspection> answer) {
        answers.put(projectId, answer);
    }

    public void reset() {
        answers.clear();
    }
}
