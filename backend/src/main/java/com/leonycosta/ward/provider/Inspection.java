package com.leonycosta.ward.provider;

import java.util.List;

// What a provider found on one run: its products, in the order the box shows them.
public record Inspection(List<ProductReport> products) {

    public Inspection {
        products = List.copyOf(products);
    }
}
