package com.leonycosta.ward.provider.cloudflare;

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
import java.util.Map;
import java.util.Optional;
import java.util.Set;

// Layer 1 of a Cloudflare check: Cloudflare's public status page (cloudflarestatus.com, an Atlassian Statuspage), its
// summary.json, which needs no key. For a product (its component's exact name: "Workers", "Pages", "R2"…), the worst of:
//   the component's own status:   major_outage, partial_outage → DOWN; degraded_performance, under_maintenance → WARNING
//   its unresolved incidents:     impact critical, major → DOWN; minor, none → WARNING
// The hundreds of data-centre components ("São Paulo, Brazil - (GRU)") never match a product's name, so a data centre
// down does not turn a product red: Cloudflare sends traffic elsewhere.
//
// The page is read at most once a minute and shared by every project. If it does not answer, the last answer is kept
// (or none) and the next check tries again: a status page down must not turn every project red.
final class CloudflareStatusPage {

    private static final Logger log = LoggerFactory.getLogger(CloudflareStatusPage.class);
    private static final Duration FRESH = Duration.ofMinutes(1);
    private static final Set<String> COMPONENT_DOWN = Set.of("major_outage", "partial_outage");
    private static final Set<String> COMPONENT_WARNING = Set.of("degraded_performance", "under_maintenance");
    private static final Set<String> INCIDENT_DOWN = Set.of("critical", "major");

    // What the page says about a product: DOWN or WARNING, and why (the incident's name, or "Workers: major outage")
    record Notice(ProductStatus status, String description) {
    }

    private record Read(Map<String, Notice> byComponent, Instant at) {
    }

    private final String url;
    private final RestClient http;
    private final Clock clock;
    private volatile Read last;

    CloudflareStatusPage(String baseUrl, RestClient http, Clock clock) {
        this.url = baseUrl + "/api/v2/summary.json";
        this.http = http;
        this.clock = clock;
    }

    Optional<Notice> notice(String component) {
        return Optional.ofNullable(read().get(component));
    }

    private synchronized Map<String, Notice> read() {
        Instant now = clock.instant();
        Read read = last;
        if (read != null && read.at().plus(FRESH).isAfter(now)) {
            return read.byComponent();
        }
        try {
            JsonNode page = http.get().uri(URI.create(url)).retrieve().body(JsonNode.class);
            last = new Read(notices(page), now);
        } catch (RuntimeException e) {
            log.warn("Cloudflare's status page did not answer ({}); layer 1 skipped", e.getMessage());
            // keep the last answer, but try again on the next check
            last = new Read(read == null ? Map.of() : read.byComponent(), now.minus(FRESH));
        }
        return last.byComponent();
    }

    private static Map<String, Notice> notices(JsonNode page) {
        Map<String, Notice> byName = new HashMap<>();
        Map<String, String> nameById = new HashMap<>();
        if (page == null) {
            return byName;
        }
        for (JsonNode c : list(page.get("components"))) {
            String name = text(c, "name");
            String status = text(c, "status");
            nameById.put(text(c, "id"), name);
            if (COMPONENT_DOWN.contains(status)) {
                worse(byName, name, new Notice(ProductStatus.DOWN, name + ": " + status.replace('_', ' ')));
            } else if (COMPONENT_WARNING.contains(status)) {
                worse(byName, name, new Notice(ProductStatus.WARNING, name + ": " + status.replace('_', ' ')));
            }
        }
        for (JsonNode i : list(page.get("incidents"))) {
            String status = text(i, "status");
            if (status.equals("resolved") || status.equals("postmortem")) {
                continue;
            }
            ProductStatus level = INCIDENT_DOWN.contains(text(i, "impact")) ? ProductStatus.DOWN : ProductStatus.WARNING;
            for (JsonNode c : list(i.get("components"))) {
                String name = nameById.getOrDefault(text(c, "id"), text(c, "name"));
                worse(byName, name, new Notice(level, text(i, "name")));
            }
        }
        return byName;
    }

    // keeps the worst notice per component (DOWN over WARNING; the first one found on a tie)
    private static void worse(Map<String, Notice> byName, String name, Notice notice) {
        Notice now = byName.get(name);
        if (now == null || (now.status() == ProductStatus.WARNING && notice.status() == ProductStatus.DOWN)) {
            byName.put(name, notice);
        }
    }

    private static List<JsonNode> list(JsonNode node) {
        return node == null || !node.isArray() ? List.of() : node.valueStream().toList();
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? "" : value.asString();
    }
}
