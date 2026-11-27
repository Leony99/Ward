package com.leonycosta.ward.provider.neon;

import com.leonycosta.ward.provider.ProductStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

// Layer 1 of a Neon check: neonstatus.com, a status.io page, read through status.io's public API (no key):
// result.status[] are components ("Database Connectivity", "Console API"…), each with containers per region
// ("AWS sa-east-1", "AWS US-East-2", "Global") and a status code. Each product follows its own component (the database
// "Database Connectivity", Neon Auth "Managed Better Auth"…), in the container of the database's region:
//   400 Partial Service Disruption, 500 Service Disruption                          → DOWN
//   200 Planned Maintenance, 300 Degraded Performance, 600 Security Event            → WARNING
//   100 Operational, or no container for the region                                 → nothing
// Regions match ignoring case, spaces, dashes and an "AWS" prefix: the host's "us-east-2" is the page's
// "AWS US-East-2"; Azure's "azure-eastus2" is "Azure eastus2".
//
// The page is read at most once a minute and shared by every project. If it does not answer, the last answer is kept
// (or none): a status page down must not turn a project red.
final class NeonStatusPage {

    private static final Logger log = LoggerFactory.getLogger(NeonStatusPage.class);
    private static final Duration FRESH = Duration.ofMinutes(1);
    private static final Set<Integer> DOWN = Set.of(400, 500);
    private static final Set<Integer> WARNING = Set.of(200, 300, 600);

    // What the page says about the database's region: DOWN or WARNING, and why
    record Notice(ProductStatus status, String description) {
    }

    // by component and region ("Database Connectivity|saeast1")
    private record Read(Map<String, Notice> byRegion, Instant at) {
    }

    private final String url;
    private final RestClient http;
    private final Clock clock;
    private volatile Read last;

    NeonStatusPage(String url, RestClient http, Clock clock) {
        this.url = url;
        this.http = http;
        this.clock = clock;
    }

    Optional<Notice> notice(String component, String region) {
        if (region == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(read().get(component + "|" + normalize(region)));
    }

    private synchronized Map<String, Notice> read() {
        Instant now = clock.instant();
        Read read = last;
        if (read != null && read.at().plus(FRESH).isAfter(now)) {
            return read.byRegion();
        }
        try {
            JsonNode page = http.get().uri(URI.create(url)).retrieve().body(JsonNode.class);
            last = new Read(notices(page), now);
        } catch (RuntimeException e) {
            log.warn("Neon's status page did not answer ({}); layer 1 skipped", e.getMessage());
            // keep the last answer, but try again on the next check
            last = new Read(read == null ? Map.of() : read.byRegion(), now.minus(FRESH));
        }
        return last.byRegion();
    }

    private static Map<String, Notice> notices(JsonNode page) {
        Map<String, Notice> byRegion = new HashMap<>();
        JsonNode result = page == null ? null : page.get("result");
        for (JsonNode component : list(result == null ? null : result.get("status"))) {
            String name = text(component, "name");
            for (JsonNode container : list(component.get("containers"))) {
                JsonNode code = container.get("status_code");
                int status = code == null ? 100 : code.asInt();
                String where = text(container, "name");
                String description = name + " (" + where + "): " + text(container, "status");
                String key = name + "|" + normalize(where);
                if (DOWN.contains(status)) {
                    byRegion.put(key, new Notice(ProductStatus.DOWN, description));
                } else if (WARNING.contains(status)) {
                    byRegion.put(key, new Notice(ProductStatus.WARNING, description));
                }
            }
        }
        return byRegion;
    }

    // "AWS US-East-2" and "us-east-2" → "useast2"; "Azure eastus2" and "azure-eastus2" → "azureeastus2"
    private static String normalize(String region) {
        String s = region.toLowerCase(Locale.ROOT).strip();
        if (s.startsWith("aws ")) {
            s = s.substring(4);
        }
        return s.replaceAll("[^a-z0-9]", "");
    }

    private static List<JsonNode> list(JsonNode node) {
        return node == null || !node.isArray() ? List.of() : node.valueStream().toList();
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? "" : value.asString();
    }
}
