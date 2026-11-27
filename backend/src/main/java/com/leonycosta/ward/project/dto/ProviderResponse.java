package com.leonycosta.ward.project.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// A box on the map: a provider connected to the project, with its products in order.
//   name:        the provider's name ("Google Cloud"), or its key if Ward no longer has that provider
//   account:     whose key it uses ("pack-prod · ward-reader@…"; null for providers without a key). The key never
//                comes back
//   unreachable: the provider's API failed or refused access on the last run (error says why)
//   inspectedAt: the last time Ward read this provider since it started (null = not yet)
//   resources:   the resources ticked for this project, by product key (null for providers that do not choose)
public record ProviderResponse(UUID id, String provider, String name, String account, boolean unreachable,
                               DetailResponse error,
                               Instant inspectedAt, List<ProductResponse> products,
                               Map<String, List<String>> resources) {
}
