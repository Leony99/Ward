package com.leonycosta.ward.provider.cloudflare;

import com.leonycosta.ward.provider.Catalog;
import com.leonycosta.ward.provider.Catalog.CatalogProduct;
import com.leonycosta.ward.provider.Catalog.Check;

import java.util.List;
import java.util.Map;

// The Cloudflare products Ward knows, in the order a box shows them, and the token's permissions it needs.
final class CloudflareProducts {

    // key: stable, stored; name: shown on the row; statusComponent: its exact name on cloudflarestatus.com
    record Product(String key, String name, String statusComponent) {
    }

    static final String WORKERS = "workers";
    static final String PAGES = "pages";
    static final String R2 = "r2";
    static final String D1 = "d1";
    static final String KV = "kv";

    static final List<Product> ALL = List.of(
            new Product(WORKERS, "Cloudflare Workers", "Workers"),
            new Product(PAGES, "Cloudflare Pages", "Pages"),
            new Product(R2, "Cloudflare R2", "R2"),
            new Product(D1, "Cloudflare D1", "D1"),
            new Product(KV, "Workers KV", "Workers KV"));

    // The Read permissions the token must have (their names in Cloudflare's dashboard), one account only. Reading the
    // token's own permissions (to confirm it can only read) also needs "API Tokens Read", which is not listed: without
    // it Ward cannot read the token's details at all, and says so.
    static final List<String> REQUIRED = List.of(
            "Workers Scripts Read",
            "Account Analytics Read",
            "Pages Read",
            "Workers R2 Storage Read",
            "D1 Read",
            "Workers KV Storage Read",
            "Zone Read",
            "SSL and Certificates Read",
            "Workers Routes Read");

    // What CloudflareProvider checks, product by product (keep in step with its inspect)
    private static final Map<String, List<Check>> CHECKS = Map.of(
            WORKERS, List.of(
                    Check.down("catalog.cloudflare-no-deployment"),
                    Check.down("catalog.cloudflare-domain-inactive"),
                    Check.down("catalog.cloudflare-certificate"),
                    Check.down("catalog.cloudflare-limit-reached"),
                    Check.warning("catalog.cloudflare-certificate-expiring"),
                    Check.warning("catalog.cloudflare-limit-close")),
            PAGES, List.of(
                    Check.down("catalog.cloudflare-no-deployment"),
                    Check.down("catalog.cloudflare-domain-inactive")),
            D1, List.of(
                    Check.down("catalog.cloudflare-database-full"),
                    Check.warning("catalog.cloudflare-database-close")));

    static Catalog catalog() {
        return new Catalog("https://www.cloudflarestatus.com",
                List.of(Check.down("catalog.cloudflare-gone")),
                ALL.stream().map(p -> new CatalogProduct(p.name(), p.statusComponent(),
                        CHECKS.getOrDefault(p.key(), List.of(Check.EXISTS)))).toList());
    }

    static Product byKey(String key) {
        return ALL.stream().filter(p -> p.key().equals(key)).findFirst().orElseThrow();
    }

    private CloudflareProducts() {
    }
}
