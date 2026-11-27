package com.leonycosta.ward.provider.cloudflare;

import com.leonycosta.ward.provider.Catalog;
import com.leonycosta.ward.provider.Catalog.CatalogProduct;
import com.leonycosta.ward.provider.Catalog.Check;
import com.leonycosta.ward.provider.CatalogFile;
import tools.jackson.databind.JsonNode;

import java.util.List;

// The Cloudflare products Ward knows, in the order a box shows them, and the token's permissions it needs, read from
// the catalog file (src/main/resources/catalog/cloudflare.json).
final class CloudflareProducts {

    // key: stable, stored; name: shown on the row; statusComponent: its exact name on cloudflarestatus.com;
    // list: where the account's resources are listed (under /accounts/{id}); listField: the field holding the list
    // (null: the result itself); nameField: the field that names a resource; checks: what layer 2 checks (empty =
    // exists = up; keep in step with CloudflareProvider's inspect)
    record Product(String key, String name, String statusComponent, String list, String listField, String nameField,
                   List<Check> checks) {
    }

    static final String WORKERS = "workers";
    static final String PAGES = "pages";
    static final String D1 = "d1";

    private static final JsonNode FILE = CatalogFile.read("cloudflare.json");

    static final List<Product> ALL = FILE.get("products").valueStream()
            .map(p -> new Product(CatalogFile.text(p, "key"), CatalogFile.text(p, "name"),
                    CatalogFile.text(p, "statusComponent"), CatalogFile.text(p, "list"), CatalogFile.text(p, "listField"),
                    CatalogFile.text(p, "nameField"), CatalogFile.checks(p, "checks")))
            .toList();

    // The Read permissions the token must have (their names in Cloudflare's dashboard), one account only. Reading the
    // token's own permissions (to confirm it can only read) also needs "API Tokens Read", which is not listed: without
    // it Ward cannot read the token's details at all, and says so.
    static final List<String> REQUIRED = CatalogFile.texts(FILE, "required");

    static Catalog catalog() {
        return new Catalog(CatalogFile.text(FILE, "statusPage"), CatalogFile.checks(FILE, "everyProduct"),
                ALL.stream().map(p -> new CatalogProduct(p.name(), p.statusComponent(),
                        p.checks().isEmpty() ? List.of(Check.EXISTS) : p.checks())).toList());
    }

    static Product byKey(String key) {
        return ALL.stream().filter(p -> p.key().equals(key)).findFirst().orElseThrow();
    }

    private CloudflareProducts() {
    }
}
