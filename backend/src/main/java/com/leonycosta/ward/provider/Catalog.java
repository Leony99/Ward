package com.leonycosta.ward.provider;

import java.util.List;

// What Ward watches at a provider, for the Providers page:
//   statusPage:   the public status page of layer 1 (null when there is none)
//   everyProduct: checks that apply to every product (Google: billing off)
//   products:     each product with the status-page component it follows (layer 1) and its own checks (layer 2)
// A check is a status (DOWN or WARNING; UP for "exists = up") and a message key under "catalog." that the screen
// translates.
// states: for a provider whose layer 2 reads each resource's state (Google: from the inventory), the values a product's
// resources can have and the colour of each; an empty list = a product without a state (up while it exists). null =
// the provider does not split its products this way (yet).
public record Catalog(String statusPage, List<Check> everyProduct, List<CatalogProduct> products) {

    public static final Catalog EMPTY = new Catalog(null, List.of(), List.of());

    public Catalog {
        everyProduct = List.copyOf(everyProduct);
        products = List.copyOf(products);
    }

    public record CatalogProduct(String name, String statusComponent, List<Check> checks, List<StateValue> states) {
        public CatalogProduct {
            checks = List.copyOf(checks);
            states = states == null ? null : List.copyOf(states);
        }

        public CatalogProduct(String name, String statusComponent, List<Check> checks) {
            this(name, statusComponent, checks, null);
        }
    }

    // a state a resource can be in ("RUNNABLE") and its colour
    public record StateValue(String value, ProductStatus status) {
    }

    public record Check(ProductStatus status, String code) {

        // a product without a state of its own: up while it exists and its provider has no incident
        public static final Check EXISTS = new Check(ProductStatus.UP, "catalog.exists");

        public static Check down(String code) {
            return new Check(ProductStatus.DOWN, code);
        }

        public static Check warning(String code) {
            return new Check(ProductStatus.WARNING, code);
        }
    }
}
