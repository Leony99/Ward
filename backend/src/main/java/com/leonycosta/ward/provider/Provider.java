package com.leonycosta.ward.provider;

// A provider Ward can connect a project to (Google Cloud, Cloudflare, Neon...). One Spring bean per provider: the
// rest of Ward only sees this interface, so a new provider is a new class and nothing else changes.
public interface Provider {

    // stable and stored in the database (project_provider.provider): "google-cloud", "cloudflare", "neon"
    String key();

    // shown on the box: "Google Cloud"
    String name();

    // How Ward connects to it: only its status page, a read-only key, or a direct read-only connection
    default ConnectionForm connectionForm() {
        return ConnectionForm.STATUS_PAGE;
    }

    // Whether connecting needs a key or a connection string (credentials): every form but the status page. Ward stores
    // it encrypted and hands it back, decrypted, in ProviderConnection on every run.
    default boolean needsCredentials() {
        return connectionForm() != ConnectionForm.STATUS_PAGE;
    }

    // What Ward watches at this provider, product by product and layer by layer (the Providers page)
    default Catalog catalog() {
        return Catalog.EMPTY;
    }

    // Checks a key before it is stored: that it works, that it can read what Ward needs, and that it cannot do more
    // than reading. Never throws for a bad key: the problems go in the Validation.
    default Validation validate(String credentials) {
        return Validation.ok(null);
    }

    // Whether the key reaches more than the monitored project (a Cloudflare account holds several sites): then the
    // person ticks which resources the project uses, and Ward only checks those (ProviderConnection.resources).
    default boolean choosesResources() {
        return false;
    }

    // The resources the key reaches, by product key, to tick (only for providers that choose resources). Never throws
    // for a bad key: answers nothing.
    default java.util.Map<String, java.util.List<String>> resources(String credentials) {
        return java.util.Map.of();
    }

    // One call per run: which products the connection has now, and the status of each. An exception means the
    // provider could not be read on this attempt.
    Inspection inspect(ProviderConnection connection);
}
