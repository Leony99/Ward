package com.leonycosta.ward.provider.cloudflare;

import com.leonycosta.ward.provider.Catalog;
import com.leonycosta.ward.provider.Catalog.CatalogProduct;
import com.leonycosta.ward.provider.Catalog.Check;
import com.leonycosta.ward.provider.Catalog.StateValue;
import com.leonycosta.ward.provider.CatalogFile;
import com.leonycosta.ward.provider.ProductStatus;
import com.leonycosta.ward.provider.StateWords;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// The Cloudflare products Ward knows — every component of cloudflarestatus.com that is a product —, in the order a box
// shows them, and the token's permissions it needs, read from the catalog file
// (src/main/resources/catalog/cloudflare.json). The same shape as Google's: layer 1 the status page, layer 2 the state
// of each resource or exists = up. What differs is how a product is found: Cloudflare has no inventory, so each product
// says where its resources are listed (the person ticks the project's ones), or that it comes with every zone, or with
// a zone whose setting turns it on.
final class CloudflareProducts {

    // list: where its resources are listed ({account}: the account id; {zone}: each zone of the account); listField:
    // the field holding the list (null: the result itself); nameField: the field that names a resource; whole: the
    // product is one resource named after it, when its list is not empty. zoneFeature: every zone has it, so it comes
    // with each ticked zone. zoneSetting: a zone has it when the setting at its path has field = value.
    // stateField (a dotted path) and states: layer 2 — its values by colour; none = no state (exists = up); a value
    // the table does not list follows the word rule. permission: the token's Read permission it needs (optional).
    record Product(String key, String name, String statusComponent, List<String> moreStatusComponents, String list,
                   String listField, String nameField, boolean whole, boolean zoneFeature, ZoneSetting zoneSetting,
                   String stateField, Map<String, ProductStatus> states, String permission) {

        List<String> statusComponents() {
            List<String> all = new ArrayList<>();
            all.add(statusComponent);
            all.addAll(moreStatusComponents);
            return all;
        }

        boolean hasState() {
            return !states.isEmpty();
        }

        // listed per zone ({zone} in its path)
        boolean perZone() {
            return list != null && list.contains("{zone}");
        }

        // the person ticks its resources (its own list), unlike what comes with a zone
        boolean ticked() {
            return list != null;
        }

        ProductStatus statusOf(String state) {
            ProductStatus known = states.get(state);
            return known != null ? known : StateWords.of(state);
        }
    }

    record ZoneSetting(String path, String field, String value) {
    }

    static final String ZONES = "zones";

    private static final JsonNode FILE = CatalogFile.read("cloudflare.json");

    static final List<Product> ALL = FILE.get("products").valueStream()
            .map(p -> new Product(CatalogFile.text(p, "key"), CatalogFile.text(p, "name"),
                    CatalogFile.text(p, "statusComponent"), CatalogFile.texts(p, "moreStatusComponents"),
                    CatalogFile.text(p, "list"), CatalogFile.text(p, "listField"), CatalogFile.text(p, "nameField"),
                    p.has("whole") && p.get("whole").asBoolean(), p.has("zoneFeature") && p.get("zoneFeature").asBoolean(),
                    zoneSetting(p.get("zoneSetting")), CatalogFile.text(p, "stateField"), states(p.get("states")),
                    CatalogFile.text(p, "permission")))
            .toList();

    private static ZoneSetting zoneSetting(JsonNode node) {
        return node == null || !node.isObject() ? null
                : new ZoneSetting(CatalogFile.text(node, "path"), CatalogFile.text(node, "field"), CatalogFile.text(node, "value"));
    }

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

    // The Read permissions every token must have (their names in Cloudflare's dashboard), one account only. Reading the
    // token's own permissions (to confirm it can only read) also needs "API Tokens Read", which is not listed: without
    // it Ward cannot read the token's details at all, and says so. Each product's own permission is optional.
    static final List<String> REQUIRED = CatalogFile.texts(FILE, "required");

    // Every permission a token given to Ward may have: the required ones, each product's own and "API Tokens Read".
    // An allow-list: a Read permission Ward does not use (some read people's data: logs, stored objects, settings)
    // is refused like a write one.
    static final java.util.Set<String> ALLOWED = allowed();

    private static java.util.Set<String> allowed() {
        java.util.Set<String> all = new java.util.TreeSet<>(REQUIRED);
        ALL.stream().map(Product::permission).filter(java.util.Objects::nonNull).forEach(all::add);
        all.add("API Tokens Read");
        return Collections.unmodifiableSet(all);
    }

    // Components of cloudflarestatus.com no account shows (a site, the dashboard, a public service), with why
    static final Map<String, String> NOT_DETECTABLE = notDetectable();

    private static Map<String, String> notDetectable() {
        Map<String, String> all = new LinkedHashMap<>();
        JsonNode list = FILE.get("notDetectable");
        if (list != null) {
            list.forEach(n -> all.put(CatalogFile.text(n, "component"), CatalogFile.text(n, "why")));
        }
        return Collections.unmodifiableMap(all);
    }

    // For the Providers page: a product with a state shows its values and colours; one without, "exists = up"
    static Catalog catalog() {
        return new Catalog(CatalogFile.text(FILE, "statusPage"), CatalogFile.checks(FILE, "everyProduct"),
                ALL.stream().map(p -> new CatalogProduct(p.name(), p.statusComponent(),
                        p.hasState() ? List.of() : List.of(Check.EXISTS),
                        p.states().entrySet().stream().map(e -> new StateValue(e.getKey(), e.getValue())).toList()))
                        .toList());
    }

    static Product byKey(String key) {
        return ALL.stream().filter(p -> p.key().equals(key)).findFirst().orElseThrow();
    }

    private CloudflareProducts() {
    }
}
