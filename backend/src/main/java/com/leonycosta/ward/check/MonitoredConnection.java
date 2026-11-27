package com.leonycosta.ward.check;

import java.util.List;
import java.util.UUID;

// A provider connected to a monitored project (a box), with the products Ward already knows in it. The tick compares
// what the provider reports with these, so it only writes to the database when something changed. credentials: the
// key, still encrypted (decrypted only for the length of an inspection); null when the provider needs none.
// resources: the ones ticked for the project (providers that choose resources; empty otherwise).
public record MonitoredConnection(UUID connectionId, String provider, String providerName, byte[] credentials,
                                  List<KnownProduct> products, java.util.Map<String, List<String>> resources) {

    // A product already stored (provider_product), as the cache loaded it
    public record KnownProduct(UUID id, String product, String name, List<String> resources, int position,
                               boolean background) {

        public KnownProduct {
            resources = List.copyOf(resources);
        }
    }

    public MonitoredConnection {
        products = List.copyOf(products);
        resources = resources == null ? java.util.Map.of() : java.util.Map.copyOf(resources);
    }

    public MonitoredConnection(UUID connectionId, String provider, String providerName, byte[] credentials,
                               List<KnownProduct> products) {
        this(connectionId, provider, providerName, credentials, products, java.util.Map.of());
    }
}
