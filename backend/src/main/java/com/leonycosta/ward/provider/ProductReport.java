package com.leonycosta.ward.provider;

import java.util.List;

// One product of a provider, as the provider sees it now.
//   product:   a stable key chosen by the provider ("cloud-run")
//   name:      shown as is ("Google Cloud Run"); never a resource name
//   resources: the names of its resources ("pack-api"), shown only on click; may be empty
//   detail:    a short explanation, as a message key with arguments (null when there is nothing to say)
public record ProductReport(String product, String name, List<String> resources, ProductStatus status,
                            Detail detail) {

    public ProductReport {
        resources = List.copyOf(resources);
    }
}
