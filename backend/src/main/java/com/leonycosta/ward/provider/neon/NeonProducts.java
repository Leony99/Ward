package com.leonycosta.ward.provider.neon;

import com.leonycosta.ward.provider.Catalog;
import com.leonycosta.ward.provider.Catalog.CatalogProduct;
import com.leonycosta.ward.provider.Catalog.Check;
import com.leonycosta.ward.provider.Catalog.StateValue;
import com.leonycosta.ward.provider.CatalogFile;
import com.leonycosta.ward.provider.ProductStatus;
import tools.jackson.databind.JsonNode;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// The Neon products Ward knows — every component of neonstatus.com —, read from the catalog file
// (src/main/resources/catalog/neon.json). The same shape as Google's and Cloudflare's: layer 1 the status page (in the
// database's region), layer 2 the state or exists = up. What differs is how a product is found: Neon's API key cannot be
// made read-only, so Ward connects to the database itself and finds everything there — the database always, another
// product when its query (foundBy) returns a row.
final class NeonProducts {

    // states: the database's connection by colour (connected, unreachable, quota-exceeded); none = no state (up while
    // the database has it). foundBy: the query that says the database has it; null for the database itself.
    record Product(String key, String name, String statusComponent, Map<String, ProductStatus> states, String foundBy) {

        boolean hasState() {
            return !states.isEmpty();
        }
    }

    static final String DATABASE = "postgres";

    private static final JsonNode FILE = CatalogFile.read("neon.json");

    static final List<Product> ALL = FILE.get("products").valueStream()
            .map(p -> new Product(CatalogFile.text(p, "key"), CatalogFile.text(p, "name"),
                    CatalogFile.text(p, "statusComponent"), states(p.get("states")), CatalogFile.text(p, "foundBy")))
            .toList();

    // {"UP": [...], "WARNING": [...], "DOWN": [...]} → value → colour, in that order
    private static Map<String, ProductStatus> states(JsonNode node) {
        if (node == null || !node.isObject()) {
            return Map.of();
        }
        Map<String, ProductStatus> states = new LinkedHashMap<>();
        for (ProductStatus status : List.of(ProductStatus.UP, ProductStatus.WARNING, ProductStatus.DOWN)) {
            CatalogFile.texts(node, status.name()).forEach(value -> states.put(value, status));
        }
        return Collections.unmodifiableMap(states);
    }

    // Components of neonstatus.com no project shows from its database, with why
    static final Map<String, String> NOT_DETECTABLE = notDetectable();

    private static Map<String, String> notDetectable() {
        Map<String, String> all = new LinkedHashMap<>();
        JsonNode list = FILE.get("notDetectable");
        if (list != null) {
            list.forEach(n -> all.put(CatalogFile.text(n, "component"), CatalogFile.text(n, "why")));
        }
        return Collections.unmodifiableMap(all);
    }

    // For the Providers page: the database with its states; the others "exists = up"
    static Catalog catalog() {
        return new Catalog(CatalogFile.text(FILE, "statusPage"), List.of(),
                ALL.stream().map(p -> new CatalogProduct(p.name(), p.statusComponent(),
                        p.hasState() ? List.of() : List.of(Check.EXISTS),
                        p.states().entrySet().stream().map(e -> new StateValue(e.getKey(), e.getValue())).toList()))
                        .toList());
    }

    static Product byKey(String key) {
        return ALL.stream().filter(p -> p.key().equals(key)).findFirst().orElseThrow();
    }

    private NeonProducts() {
    }
}
