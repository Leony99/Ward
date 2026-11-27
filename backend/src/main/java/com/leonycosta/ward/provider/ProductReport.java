package com.leonycosta.ward.provider;

import java.util.List;

// One product of a provider, as the provider sees it now.
//   product:    a stable key chosen by the provider ("cloud-run")
//   name:       shown as is ("Google Cloud Run"); never a resource name
//   resources:  the names of its resources ("pack-api"), shown only on click; may be empty
//   detail:     a short explanation, as a message key with arguments (null when there is nothing to say)
//   background: the app does not depend on it — what the provider creates by itself (Google's build bucket, the default
//               network, the log buckets). It is still watched, but it never stops the project, so a DOWN becomes a
//               WARNING with the same reason (Leony's rule: red is only what keeps the project from working).
public record ProductReport(String product, String name, List<String> resources, ProductStatus status,
                            Detail detail, boolean background) {

    public ProductReport {
        resources = List.copyOf(resources);
        if (background && status == ProductStatus.DOWN) {
            status = ProductStatus.WARNING;
        }
    }

    // a product of the app (what every provider reported before the background mark)
    public ProductReport(String product, String name, List<String> resources, ProductStatus status, Detail detail) {
        this(product, name, resources, status, detail, false);
    }

    // the same report, marked as background or not (a DOWN becomes a WARNING when it is)
    public ProductReport asBackground(boolean isBackground) {
        return new ProductReport(product, name, resources, status, detail, isBackground);
    }
}
