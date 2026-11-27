package com.leonycosta.ward.provider;

import com.leonycosta.ward.config.NotFoundException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// GET /api/providers: the providers a project can be connected to, sorted by name: [{key, name, connectionForm,
// needsCredentials, choosesResources, catalog}] (catalog: what Ward watches, see Catalog).
// POST /api/providers/{key}/validate: checks a key without saving it (the guide's "Check key"), {account, problems,
// resources} (resources: what the key reaches, to tick, for providers that choose resources).
@RestController
public class ProviderController {

    public record ProviderInfo(String key, String name, ConnectionForm connectionForm, boolean needsCredentials,
                               boolean choosesResources, Catalog catalog) {
    }

    public record KeyRequest(String credentials) {

        @Override
        public String toString() {
            return "KeyRequest[…]";
        }
    }

    private final ProviderRegistry registry;

    public ProviderController(ProviderRegistry registry) {
        this.registry = registry;
    }

    @GetMapping("/api/providers")
    public List<ProviderInfo> providers() {
        return registry.available().stream()
                .map(p -> new ProviderInfo(p.key(), p.name(), p.connectionForm(), p.needsCredentials(),
                        p.choosesResources(), p.catalog()))
                .toList();
    }

    @PostMapping("/api/providers/{key}/validate")
    public Validation validate(@PathVariable String key, @RequestBody KeyRequest request) {
        Provider provider = registry.find(key).orElseThrow(() -> new NotFoundException("error.provider.not-found"));
        return provider.validate(request.credentials() == null ? "" : request.credentials());
    }
}
