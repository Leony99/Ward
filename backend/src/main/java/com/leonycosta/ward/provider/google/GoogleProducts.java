package com.leonycosta.ward.provider.google;

import com.leonycosta.ward.provider.Catalog;
import com.leonycosta.ward.provider.Catalog.CatalogProduct;
import com.leonycosta.ward.provider.Catalog.Check;
import com.leonycosta.ward.provider.Catalog.StateValue;
import com.leonycosta.ward.provider.CatalogFile;
import com.leonycosta.ward.provider.ProductStatus;
import com.leonycosta.ward.provider.StateWords;
import tools.jackson.databind.JsonNode;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

// The Google Cloud products Ward watches — every product of Google's status page that a project can use —, read from
// the catalog file (src/main/resources/catalog/google-cloud.json): the name on the row, its titles on Google's status
// page (layer 1, GoogleStatusPage: its own, plus wider ones such as "Operations"), how Ward finds it in a project (the
// inventory types of its resources, or its APIs turned on), the states its resources can be in (layer 2) and the names
// of the resources Google creates by itself; the APIs every project has on by default (DEFAULT_APIS: a product found
// only by one of them is background); the status-page products no project shows (NOT_DETECTABLE, with why); and the
// types that are never a product of their own (IGNORED). A type in none of the lists still shows (otherKey, otherName).
final class GoogleProducts {

    // states: the value of the inventory's "state" field → its colour, from the API reference of the product. A product
    // with a table has a state (layer 2 reads it); one without (a bucket, a secret) is up while it exists. A value the
    // table does not list follows the word rule (StateWords).
    // backgroundNames: the names of resources Google creates by itself for this product ("…_cloudbuild",
    // "cloud-run-source-deploy", the "default" network); a product whose resources are all Google's own is background
    // (never red). Nothing is background by its type alone (Leony: a network the person made is part of the app).
    // apis: the APIs that mean the project uses it ("translate.googleapis.com"); with no resource of its own, an API
    // turned on still brings the product, up while it is on. moreStatusTitles: wider titles of the status page that
    // also cover it ("Operations" for Cloud Logging).
    record Product(String key, String name, String statusTitle, List<String> moreStatusTitles, List<String> assetTypes,
                   List<String> apis, Map<String, ProductStatus> states, List<Pattern> backgroundNames) {

        List<String> statusTitles() {
            List<String> all = new java.util.ArrayList<>();
            all.add(statusTitle);
            all.addAll(moreStatusTitles);
            return all;
        }

        boolean isBackgroundName(String resource) {
            return backgroundNames.stream().anyMatch(p -> p.matcher(resource).matches());
        }

        boolean hasState() {
            return !states.isEmpty();
        }

        ProductStatus statusOf(String state) {
            ProductStatus known = states.get(state);
            return known != null ? known : StateWords.of(state);
        }
    }

    static final String CLOUD_RUN = "cloud-run";
    static final String CLOUD_FUNCTIONS = "cloud-functions";

    private static final JsonNode FILE = CatalogFile.read("google-cloud.json");

    static final List<Product> ALL = FILE.get("products").valueStream()
            .map(p -> new Product(CatalogFile.text(p, "key"), CatalogFile.text(p, "name"), CatalogFile.text(p, "statusTitle"),
                    CatalogFile.texts(p, "moreStatusTitles"), CatalogFile.texts(p, "assetTypes"), CatalogFile.texts(p, "apis"),
                    states(p.get("states")),
                    CatalogFile.texts(p, "backgroundNames").stream().map(Pattern::compile).toList()))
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

    // For the Providers page: a product with a state shows its values and colours; one without, "exists = up"
    static Catalog catalog() {
        return new Catalog(CatalogFile.text(FILE, "statusPage"), CatalogFile.checks(FILE, "everyProduct"),
                ALL.stream().map(p -> new CatalogProduct(p.name(), p.statusTitle(),
                        p.hasState() ? List.of() : List.of(Check.EXISTS),
                        p.states().entrySet().stream().map(e -> new StateValue(e.getKey(), e.getValue())).toList()))
                        .toList());
    }

    // The APIs every new project has on by default, and the ones Ward itself needs on: on, they say nothing about the app
    static final java.util.Set<String> DEFAULT_APIS = java.util.Set.copyOf(CatalogFile.texts(FILE, "defaultApis"));

    // Products of Google's status page no project shows (a console, an app, a separate service), with why
    static final Map<String, String> NOT_DETECTABLE = notDetectable();

    private static Map<String, String> notDetectable() {
        Map<String, String> all = new LinkedHashMap<>();
        JsonNode list = FILE.get("notDetectable");
        if (list != null) {
            list.forEach(n -> all.put(CatalogFile.text(n, "title"), CatalogFile.text(n, "why")));
        }
        return Collections.unmodifiableMap(all);
    }

    static List<String> assetTypes() {
        return ALL.stream().flatMap(p -> p.assetTypes().stream()).toList();
    }

    // Asset types that are parts of other products (a service's revisions, a dataset's tables), transient runs or
    // project settings (enabled APIs): never a product of their own
    static final java.util.Set<String> IGNORED = java.util.Set.copyOf(CatalogFile.texts(FILE, "ignore"));

    // A type the catalog does not know: still shown, named after the type; its state, when the inventory gives one,
    // is read by the word rule (background only when Google labels all its resources as its own)
    // ("speech.googleapis.com/Config" → key "speech/Config", name "Config (speech)")
    static String otherKey(String assetType) {
        return assetType.replace(".googleapis.com", "");
    }

    static String otherName(String assetType) {
        int slash = assetType.indexOf('/');
        String service = assetType.substring(0, slash).replace(".googleapis.com", "");
        return assetType.substring(slash + 1) + " (" + service + ")";
    }

    private GoogleProducts() {
    }
}
