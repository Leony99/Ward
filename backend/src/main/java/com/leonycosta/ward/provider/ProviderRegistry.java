package com.leonycosta.ward.provider;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

// The providers Ward can connect to: every Provider bean (none is also fine: then nothing can be connected).
@Component
public class ProviderRegistry {

    private final List<Provider> providers;

    public ProviderRegistry(ObjectProvider<Provider> providers) {
        this.providers = providers.stream().sorted(Comparator.comparing(Provider::name)).toList();
    }

    // sorted by name, for the "+ Provider" list
    public List<Provider> available() {
        return providers;
    }

    public Optional<Provider> find(String key) {
        return providers.stream().filter(p -> p.key().equals(key)).findFirst();
    }
}
