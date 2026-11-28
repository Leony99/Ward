package com.leonycosta.ward.provider.cloudflare;

import com.leonycosta.ward.config.HttpClients;
import com.leonycosta.ward.provider.Catalog;
import com.leonycosta.ward.provider.ConnectionForm;
import com.leonycosta.ward.provider.Detail;
import com.leonycosta.ward.provider.Inspection;
import com.leonycosta.ward.provider.ProductReport;
import com.leonycosta.ward.provider.ProductStatus;
import com.leonycosta.ward.provider.Provider;
import com.leonycosta.ward.provider.ProviderConnection;
import com.leonycosta.ward.provider.Validation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.util.regex.Pattern;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

// Cloudflare, connected with a read-only API token that the person creates in their own account (no link between
// Ward's infrastructure and the accounts people register).
//
//   validate: the token reaches exactly one account (GET /accounts) → it is active (verify: an account-owned token at
//             /accounts/{id}/tokens/verify, a user token at /user/tokens/verify) → its own details (the same two
//             places, which need "API Tokens Read"): every permission must be one Ward uses
//             (CloudflareProducts.ALLOWED, an allow-list), and the ones Ward needs (CloudflareProducts.REQUIRED) must
//             all be there. A token that can change anything, or read what Ward does not use, is refused, naming the
//             permission. A valid token also lists the account's resources by product, to tick.
//   inspect:  the same as Google (Leony: one pattern for every provider). Only how a product is found differs: Cloudflare
//             has no inventory and a token reaches the whole account (often several sites), so the person ticks the
//             project's resources (ProviderConnection.resources) from each product's own list (CloudflareProducts); a
//             ticked zone also brings what every zone has (DNS, CDN, WAF…) and what its settings turn on (Argo…). For
//             each product found, in this order:
//               layer 1, the provider: its components on cloudflarestatus.com (CloudflareStatusPage): an outage = down,
//                        and layer 2 is not read; degraded or in maintenance = a warning, unless layer 2 finds worse;
//               then a ticked resource that no longer exists in the account = down;
//               layer 2, the project: a product with a state (a zone, a Tunnel, a Pages project's last deployment, a
//                        certificate, a health check…) takes the worst state of its ticked resources, read from its own
//                        list (stopped, paused or off = down even on purpose; a value its table does not list follows
//                        the word rule); a product without one (Workers, R2, KV, D1…) is up while it exists.
//             The app's own code is not checked.
//
// The token goes only in the Authorization header; it is never logged nor put in a problem or an exception.
@Component
public class CloudflareProvider implements Provider {

    private static final java.util.regex.Pattern SAFE_ID = java.util.regex.Pattern.compile("[A-Za-z0-9_-]{1,64}");
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    // a list longer than this many pages is read only that far
    private static final int MAX_PAGES = 50;
    // what a Cloudflare API token looks like: no spaces, quotes or line breaks
    private static final Pattern TOKEN_SHAPE = Pattern.compile("[A-Za-z0-9_-]+");
    private static final Logger log = LoggerFactory.getLogger(CloudflareProvider.class);

    // An error answer from Cloudflare (status only: its body may echo request details)
    static final class CloudflareError extends RuntimeException {
        final int status;

        CloudflareError(int status) {
            super("Cloudflare answered " + status);
            this.status = status;
        }
    }

    // Who the token is: its account, and whether it is account-owned (else a user token)
    private record Owner(String accountId, String accountName, String tokenId, boolean accountOwned) {
    }

    private final CloudflareEndpoints endpoints;
    private final RestClient http;
    final CloudflareStatusPage statusPage;

    @Autowired
    public CloudflareProvider(@Value("${ward.cloudflare.api-url}") String api,
                              @Value("${ward.cloudflare.status-url}") String status,
                              RestClient.Builder http, Clock clock) {
        this(new CloudflareEndpoints(api, status), http, clock);
    }

    CloudflareProvider(CloudflareEndpoints endpoints, RestClient.Builder http, Clock clock) {
        this.endpoints = endpoints;
        this.http = http.requestFactory(HttpClients.withTimeout(TIMEOUT)).build();
        this.statusPage = new CloudflareStatusPage(endpoints.statusPage(), this.http, clock);
    }

    @Override
    public String key() {
        return "cloudflare";
    }

    @Override
    public String name() {
        return "Cloudflare";
    }

    @Override
    public ConnectionForm connectionForm() {
        return ConnectionForm.READ_ONLY_KEY;
    }

    @Override
    public Catalog catalog() {
        return CloudflareProducts.catalog();
    }

    // a token reaches the whole account: the person ticks the project's resources
    @Override
    public boolean choosesResources() {
        return true;
    }

    @Override
    public Map<String, List<String>> resources(String credentials) {
        String token = credentials == null ? "" : credentials.strip();
        try {
            return names(inventory(accountId(token), token));
        } catch (CloudflareError e) {
            return Map.of();
        }
    }

    @Override
    public Validation validate(String credentials) {
        String token = credentials == null ? "" : credentials.strip();
        if (token.isEmpty()) {
            return Validation.problem(Detail.of("key.cloudflare-inactive"));
        }
        if (!TOKEN_SHAPE.matcher(token).matches()) {
            // e.g. the whole "test this token" curl command: never sent, never logged
            return Validation.problem(Detail.of("key.cloudflare-not-a-token"));
        }
        List<JsonNode> accounts;
        try {
            accounts = list(get("/accounts", token));
        } catch (CloudflareError e) {
            return Validation.problem(Detail.of("key.cloudflare-inactive"));
        }
        if (accounts.size() != 1) {
            return Validation.problem(Detail.of("key.cloudflare-one-account"));
        }
        String accountId = text(accounts.getFirst(), "id");
        String accountName = text(accounts.getFirst(), "name");

        Owner owner = owner(accountId, accountName, token);
        if (owner == null) {
            return Validation.problem(Detail.of("key.cloudflare-inactive"));
        }

        JsonNode details;
        try {
            details = get(owner.accountOwned()
                    ? "/accounts/" + accountId + "/tokens/" + owner.tokenId()
                    : "/user/tokens/" + owner.tokenId(), token);
        } catch (CloudflareError e) {
            log.warn("Cloudflare refused reading the token's own details (HTTP {})", e.status);
            return Validation.problem(Detail.of("key.cloudflare-cannot-confirm"));
        }
        if (!"active".equals(text(details, "status"))) {
            return Validation.problem(Detail.of("key.cloudflare-inactive"));
        }

        Set<String> granted = new LinkedHashSet<>();
        List<Detail> problems = new ArrayList<>();
        for (JsonNode policy : list(details.get("policies"))) {
            boolean allow = !"deny".equals(text(policy, "effect"));
            for (JsonNode group : list(policy.get("permission_groups"))) {
                String name = text(group, "name");
                if (allow) {
                    granted.add(name);
                }
            }
        }
        for (String name : granted) {
            if (!name.endsWith(" Read")) {
                problems.add(Detail.of("key.cloudflare-can-write", name));
            } else if (!CloudflareProducts.ALLOWED.contains(name)) {
                problems.add(Detail.of("key.cloudflare-not-used", name));
            }
        }
        for (String needed : CloudflareProducts.REQUIRED) {
            if (!granted.contains(needed)) {
                problems.add(Detail.of("key.cloudflare-missing", needed));
            }
        }
        if (!problems.isEmpty()) {
            return new Validation(null, problems);
        }
        Validation ok = Validation.ok(accountName + " · " + text(details, "name"));
        try {
            return ok.withResources(names(inventory(accountId, token)));
        } catch (CloudflareError e) {
            return ok;
        }
    }

    // The token's id and kind: account-owned tokens verify under their account, user tokens under /user. Null when
    // neither knows it, or it is not active.
    private Owner owner(String accountId, String accountName, String token) {
        for (boolean accountOwned : new boolean[]{true, false}) {
            try {
                JsonNode verified = get(accountOwned ? "/accounts/" + id(accountId) + "/tokens/verify" : "/user/tokens/verify", token);
                if (!"active".equals(text(verified, "status"))) {
                    return null;
                }
                return new Owner(accountId, accountName, id(text(verified, "id")), accountOwned);
            } catch (CloudflareError e) {
                // not this kind of token: try the other
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ inventory

    // A resource of a ticked product: its name (as shown and ticked) and Cloudflare's answer for it (null for a product
    // that is one resource as a whole)
    private record Found(String name, JsonNode body) {
    }

    // The account's resources, by product key, for the products the person ticks (only the ones with resources; a list
    // the token cannot read is left out)
    private Map<String, List<Found>> inventory(String accountId, String token) {
        Map<String, List<Found>> found = new LinkedHashMap<>();
        List<JsonNode> zones = null;
        for (CloudflareProducts.Product product : CloudflareProducts.ALL) {
            if (!product.ticked()) {
                continue;
            }
            List<JsonNode> resources = new ArrayList<>();
            if (product.perZone()) {
                if (zones == null) {
                    zones = zones(accountId, token);
                }
                for (JsonNode zone : zones) {
                    resources.addAll(listed(product, place(product.list(), accountId, text(zone, "id")), token));
                }
            } else {
                resources = listed(product, place(product.list(), accountId, null), token);
            }
            if (resources.isEmpty()) {
                continue;
            }
            found.put(product.key(), product.whole()
                    ? List.of(new Found(product.name(), null))
                    : resources.stream().map(r -> new Found(text(r, product.nameField()), r)).toList());
        }
        return found;
    }

    private static Map<String, List<String>> names(Map<String, List<Found>> inventory) {
        Map<String, List<String>> names = new LinkedHashMap<>();
        inventory.forEach((product, resources) -> names.put(product, resources.stream().map(Found::name).toList()));
        return names;
    }

    // the account's zones, as Cloudflare lists them (empty when the token cannot read them)
    private List<JsonNode> zones(String accountId, String token) {
        CloudflareProducts.Product zones = CloudflareProducts.byKey(CloudflareProducts.ZONES);
        return listed(zones, place(zones.list(), accountId, null), token);
    }

    private static String place(String path, String accountId, String zoneId) {
        String placed = path.replace("{account}", id(accountId));
        return zoneId == null ? placed : placed.replace("{zone}", id(zoneId));
    }

    // An id Cloudflare gave, before it goes into a path: only letters, digits, "_" and "-" (Cloudflare's are hex), so
    // no answer can change the path or the query Ward asks next
    static String id(String value) {
        if (value == null || !SAFE_ID.matcher(value).matches()) {
            throw new CloudflareError(502);
        }
        return value;
    }

    private String accountId(String token) {
        List<JsonNode> accounts = list(get("/accounts", token));
        if (accounts.size() != 1) {
            throw new CloudflareError(403);
        }
        return text(accounts.getFirst(), "id");
    }

    // ------------------------------------------------------------------ inspection

    @Override
    public Inspection inspect(ProviderConnection connection) {
        String token = connection.credentials() == null ? "" : connection.credentials().strip();
        String accountId = accountId(token);
        Map<String, List<Found>> inventory = inventory(accountId, token);
        List<String> tickedZones = connection.resources().getOrDefault(CloudflareProducts.ZONES, List.of());
        Map<String, String> zoneIds = new LinkedHashMap<>();
        if (!tickedZones.isEmpty()) {
            zones(accountId, token).forEach(z -> zoneIds.put(text(z, "name"), text(z, "id")));
        }

        List<ProductReport> products = new ArrayList<>();
        for (CloudflareProducts.Product product : CloudflareProducts.ALL) {
            List<String> names = found(product, connection, tickedZones, zoneIds, token);
            if (names.isEmpty()) {
                continue;
            }
            // layer 1, the provider (an outage on any of its components wins over a notice)
            Optional<CloudflareStatusPage.Notice> notice = product.statusComponents().stream()
                    .map(statusPage::notice).flatMap(Optional::stream)
                    .min((x, y) -> Boolean.compare(y.status() == ProductStatus.DOWN, x.status() == ProductStatus.DOWN));
            if (notice.isPresent() && notice.get().status() == ProductStatus.DOWN) {
                products.add(new ProductReport(product.key(), product.name(), names, ProductStatus.DOWN,
                        Detail.of("detail.provider-incident", notice.get().description())));
                continue;
            }
            ProductStatus status = ProductStatus.UP;
            Detail detail = null;
            if (product.ticked()) {
                // a ticked resource the account no longer has
                Map<String, JsonNode> existing = new LinkedHashMap<>();
                inventory.getOrDefault(product.key(), List.of()).forEach(r -> existing.put(r.name(), r.body()));
                Optional<String> gone = names.stream().filter(n -> !existing.containsKey(n)).findFirst();
                if (gone.isPresent()) {
                    products.add(new ProductReport(product.key(), product.name(), names, ProductStatus.DOWN,
                            Detail.of("detail.cloudflare-gone", gone.get())));
                    continue;
                }
                // layer 2, the project: the worst state of its resources
                if (product.hasState()) {
                    for (String name : names) {
                        String state = at(existing.get(name), product.stateField());
                        if (state == null) {
                            continue;
                        }
                        ProductStatus s = product.statusOf(state);
                        if (rank(s) > rank(status)) {
                            status = s;
                            detail = Detail.of("detail.resource-state", name, state);
                        }
                    }
                }
            }
            // a notice on the status page is a warning, unless layer 2 found worse
            if (notice.isPresent() && status == ProductStatus.UP) {
                status = ProductStatus.WARNING;
                detail = Detail.of("detail.provider-notice", notice.get().description());
            }
            products.add(new ProductReport(product.key(), product.name(), names, status, detail));
        }
        return new Inspection(products);
    }

    // What a product covers in this project: its ticked resources; for what every zone has, the ticked zones; for what
    // a zone's setting turns on, the ticked zones where it is on
    private List<String> found(CloudflareProducts.Product product, ProviderConnection connection, List<String> tickedZones,
                               Map<String, String> zoneIds, String token) {
        if (product.ticked()) {
            return connection.resources().getOrDefault(product.key(), List.of());
        }
        if (product.zoneFeature()) {
            return tickedZones;
        }
        CloudflareProducts.ZoneSetting setting = product.zoneSetting();
        List<String> on = new ArrayList<>();
        for (String zone : tickedZones) {
            String id = zoneIds.get(zone);
            JsonNode answer = id == null ? null : optional(setting.path().replace("{zone}", id(id)), token);
            if (setting.value().equals(at(answer, setting.field()))) {
                on.add(zone);
            }
        }
        return on;
    }

    // a dotted path in a resource ("latest_deployment.latest_stage.status") as text; null when it is not there
    private static String at(JsonNode node, String path) {
        JsonNode value = node;
        for (String part : path.split("\\.")) {
            value = value == null ? null : value.get(part);
        }
        return value == null || value.isNull() || value.isObject() || value.isArray() ? null : value.asString();
    }

    private static int rank(ProductStatus status) {
        return switch (status) {
            case DOWN -> 2;
            case WARNING -> 1;
            default -> 0;
        };
    }

    // ------------------------------------------------------------------ HTTP

    // GET on Cloudflare's API with the token; the "result" of its envelope
    private JsonNode get(String path, String token) {
        JsonNode body = envelope(path, token);
        return body == null ? null : body.get("result");
    }

    // A product's whole list, page by page (Cloudflare's result_info.total_pages), from the field the catalog names;
    // empty when the token cannot read it
    private List<JsonNode> listed(CloudflareProducts.Product product, String path, String token) {
        List<JsonNode> items = new ArrayList<>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            JsonNode body;
            try {
                body = envelope(page == 1 ? path : path + (path.contains("?") ? "&" : "?") + "page=" + page, token);
            } catch (CloudflareError e) {
                break;
            }
            JsonNode result = body == null ? null : body.get("result");
            items.addAll(list(product.listField() == null || result == null ? result : result.get(product.listField())));
            JsonNode info = body == null ? null : body.get("result_info");
            JsonNode total = info == null ? null : info.get("total_pages");
            if (total == null || page >= total.asInt(1)) {
                break;
            }
        }
        return items;
    }

    // GET on Cloudflare's API with the token: its whole envelope (result, result_info)
    private JsonNode envelope(String path, String token) {
        try {
            JsonNode body = http.get()
                    .uri(URI.create(endpoints.api() + path))
                    .headers(h -> h.setBearerAuth(token))
                    .retrieve()
                    .body(JsonNode.class);
            if (body != null && body.get("success") != null && !body.get("success").asBoolean()) {
                throw new CloudflareError(200);
            }
            return body;
        } catch (RestClientResponseException e) {
            // only the status: the body is not kept
            throw new CloudflareError(e.getStatusCode().value());
        } catch (IllegalArgumentException e) {
            // a header the token cannot form: its message would carry the token, so it is dropped
            throw new CloudflareError(0);
        }
    }

    // A read a missing permission or a missing thing may refuse: null instead of failing the whole inspection
    private JsonNode optional(String path, String token) {
        try {
            return get(path, token);
        } catch (CloudflareError e) {
            return null;
        }
    }

    static List<JsonNode> list(JsonNode node) {
        return node == null || !node.isArray() ? List.of() : node.valueStream().toList();
    }

    static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? "" : value.asString();
    }
}
