package com.leonycosta.ward.provider.google;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

// Layer 1 of a Google check: Google's public status page (status.cloud.google.com/incidents.json), which needs no key.
// An incident counts for a product when it is still open (no end), names the product, and is in a region of the
// project's resources: the same region, global, or any region for a multi-region resource (US, EU…), since any of its
// regions may be the one failing. A disruption or outage stops the product (outage = true); an informative one is a
// warning.
//
// The page is read at most once a minute and shared by every project. If it does not answer, the last answer is kept
// (or none): a status page down must not turn every project red.
final class GoogleStatusPage {

    private static final Logger log = LoggerFactory.getLogger(GoogleStatusPage.class);
    private static final Duration FRESH = Duration.ofMinutes(1);
    // outages stop the product (red); a notice is a warning (yellow)
    private static final Set<String> OUTAGE = Set.of("SERVICE_DISRUPTION", "SERVICE_OUTAGE");
    private static final Set<String> NOTICE = Set.of("SERVICE_INFORMATION");

    record Incident(Set<String> products, Set<String> locations, String description, boolean outage) {
    }

    private record Read(List<Incident> incidents, Instant at) {
    }

    private final String url;
    private final RestClient http;
    private final Clock clock;
    private volatile Read last;

    GoogleStatusPage(String baseUrl, RestClient http, Clock clock) {
        this.url = baseUrl + "/incidents.json";
        this.http = http;
        this.clock = clock;
    }

    // The open incident on this product (its title on the status page) in one of these locations, if any; an outage
    // before a notice
    Optional<Incident> incident(String statusTitle, Collection<String> resourceLocations) {
        return incidents().stream()
                .filter(i -> i.products().contains(statusTitle))
                .filter(i -> affects(i.locations(), resourceLocations))
                .min((a, b) -> Boolean.compare(b.outage(), a.outage()));
    }

    private static boolean affects(Set<String> incidentLocations, Collection<String> resourceLocations) {
        if (incidentLocations.isEmpty() || incidentLocations.contains("global")) {
            return true;
        }
        for (String raw : resourceLocations) {
            String where = raw == null ? "global" : raw.toLowerCase(Locale.ROOT);
            // a region has a digit (us-central1); global and multi-regions (us, eu, asia) do not. A dual-region
            // (nam4) has one, so it counts only by its own name.
            if (where.equals("global") || !where.matches(".*\\d.*") || incidentLocations.contains(where)) {
                return true;
            }
        }
        return false;
    }

    private synchronized List<Incident> incidents() {
        Instant now = clock.instant();
        Read read = last;
        if (read != null && read.at().plus(FRESH).isAfter(now)) {
            return read.incidents();
        }
        try {
            JsonNode page = http.get().uri(java.net.URI.create(url)).retrieve().body(JsonNode.class);
            last = new Read(open(page), now);
        } catch (RuntimeException e) {
            log.warn("Google's status page did not answer ({}); layer 1 skipped", e.getMessage());
            // keep the last answer, but try again on the next check
            last = new Read(read == null ? List.of() : read.incidents(), now.minus(FRESH));
        }
        return last.incidents();
    }

    private static List<Incident> open(JsonNode page) {
        List<Incident> open = new ArrayList<>();
        if (page == null || !page.isArray()) {
            return open;
        }
        for (JsonNode i : page) {
            JsonNode end = i.get("end");
            JsonNode impact = i.get("status_impact");
            boolean ended = end != null && !end.isNull() && !end.asString().isBlank();
            boolean outage = impact != null && OUTAGE.contains(impact.asString());
            boolean notice = impact != null && NOTICE.contains(impact.asString());
            if (ended || !(outage || notice)) {
                continue;
            }
            open.add(new Incident(titles(i.get("affected_products")), ids(i.get("currently_affected_locations")),
                    i.get("external_desc") == null ? "" : i.get("external_desc").asString().strip(), outage));
        }
        return open;
    }

    private static Set<String> titles(JsonNode list) {
        Set<String> titles = new HashSet<>();
        if (list != null) {
            list.forEach(p -> {
                if (p.get("title") != null) {
                    titles.add(p.get("title").asString());
                }
            });
        }
        return titles;
    }

    private static Set<String> ids(JsonNode list) {
        Set<String> ids = new HashSet<>();
        if (list != null) {
            list.forEach(l -> {
                if (l.get("id") != null) {
                    ids.add(l.get("id").asString().toLowerCase(Locale.ROOT));
                }
            });
        }
        return ids;
    }
}
