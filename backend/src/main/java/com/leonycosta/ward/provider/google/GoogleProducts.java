package com.leonycosta.ward.provider.google;

import com.leonycosta.ward.provider.Catalog;
import com.leonycosta.ward.provider.Catalog.CatalogProduct;
import com.leonycosta.ward.provider.Catalog.Check;
import com.leonycosta.ward.provider.CatalogFile;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.regex.Pattern;

// The Google Cloud products Ward shows, in the order of the rows, read from the catalog file
// (src/main/resources/catalog/google-cloud.json): the name on the row, the name on Google's status page (layer 1 of the
// check, GoogleStatusPage), the inventory types that make each one, the names of the resources Google creates by
// itself and what layer 2 checks; and the types that are never a product of their own (IGNORED). A type in neither list
// still shows (otherKey, otherName).
final class GoogleProducts {

    // checks: what GoogleCloudProvider's layer 2 checks for it (empty = exists = up); keep in step with its inspect.
    // backgroundNames: the names of resources Google creates by itself for this product ("…_cloudbuild",
    // "cloud-run-source-deploy", the "default" network); a product whose resources are all Google's own is background
    // (never red). Nothing is background by its type alone (Leony: a network the person made is part of the app).
    record Product(String key, String name, String statusTitle, List<String> assetTypes, List<Check> checks,
                   List<Pattern> backgroundNames) {

        boolean isBackgroundName(String resource) {
            return backgroundNames.stream().anyMatch(p -> p.matcher(resource).matches());
        }
    }

    static final String CLOUD_RUN = "cloud-run";
    static final String CLOUD_SCHEDULER = "cloud-scheduler";
    static final String CLOUD_FUNCTIONS = "cloud-functions";

    private static final JsonNode FILE = CatalogFile.read("google-cloud.json");

    static final List<Product> ALL = FILE.get("products").valueStream()
            .map(p -> new Product(CatalogFile.text(p, "key"), CatalogFile.text(p, "name"), CatalogFile.text(p, "statusTitle"),
                    CatalogFile.texts(p, "assetTypes"), CatalogFile.checks(p, "checks"),
                    CatalogFile.texts(p, "backgroundNames").stream().map(Pattern::compile).toList()))
            .toList();

    static Catalog catalog() {
        return new Catalog(CatalogFile.text(FILE, "statusPage"), CatalogFile.checks(FILE, "everyProduct"),
                ALL.stream().map(p -> new CatalogProduct(p.name(), p.statusTitle(),
                        p.checks().isEmpty() ? List.of(Check.EXISTS) : p.checks())).toList());
    }

    static List<String> assetTypes() {
        return ALL.stream().flatMap(p -> p.assetTypes().stream()).toList();
    }

    // Asset types that are parts of other products (a service's revisions, a dataset's tables), transient runs or
    // project settings (enabled APIs): never a product of their own
    static final java.util.Set<String> IGNORED = java.util.Set.copyOf(CatalogFile.texts(FILE, "ignore"));

    // A type the catalog does not know: still shown, named after the type (background only when Google labels all its
    // resources as its own)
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
