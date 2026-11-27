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
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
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
//             places, which need "API Tokens Read"): every permission must be a Read one, and the ones Ward needs
//             (CloudflareProducts.REQUIRED) must all be there. A token that can change anything is refused, naming
//             the permission. A valid token also lists the account's resources by product, to tick.
//   inspect:  a Cloudflare account often holds several sites, and a token cannot be limited to some of them: Ward checks
//             only the resources ticked for the project (ProviderConnection.resources). For each product with ticked
//             resources, in this order:
//               layer 1, the provider: its component on cloudflarestatus.com (CloudflareStatusPage): an outage = down,
//                        and layer 2 is not read; degraded or in maintenance = a warning, unless layer 2 finds worse;
//               then a ticked resource that no longer exists in the account = down;
//               layer 2, the project: Workers — a published deployment; its custom domains and routes on an active
//                        zone, with an active certificate (expiring within 14 days = warning); the free plan's daily
//                        requests (100,000 per account: reached = down, 80 % = warning; a paid plan, when the token can
//                        see it, has no limit). Pages — a production deployment, its custom domains active. D1 — each
//                        database's size against its limit (500 MB free, 10 GB paid). R2 and KV — nothing of their
//                        own to read: up while they exist. A check the read-only token cannot read is skipped.
//             The Worker's own errors (exceptions in its code) are never read: the app's own code is not checked.
//
// The token goes only in the Authorization header; it is never logged nor put in a problem or an exception.
@Component
public class CloudflareProvider implements Provider {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final long FREE_DAILY_REQUESTS = 100_000;
    private static final long D1_FREE_BYTES = 500L * 1024 * 1024;
    private static final long D1_PAID_BYTES = 10L * 1024 * 1024 * 1024;
    private static final Duration CERTIFICATE_SOON = Duration.ofDays(14);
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
    private final Clock clock;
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
        this.clock = clock;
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
                JsonNode verified = get(accountOwned ? "/accounts/" + accountId + "/tokens/verify" : "/user/tokens/verify", token);
                if (!"active".equals(text(verified, "status"))) {
                    return null;
                }
                return new Owner(accountId, accountName, text(verified, "id"), accountOwned);
            } catch (CloudflareError e) {
                // not this kind of token: try the other
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ inventory

    // The account's resources by product key, each as Cloudflare returns it (only products with resources)
    private Map<String, List<JsonNode>> inventory(String accountId, String token) {
        String a = "/accounts/" + accountId;
        Map<String, List<JsonNode>> found = new LinkedHashMap<>();
        found.put(CloudflareProducts.WORKERS, list(optional(a + "/workers/scripts", token)));
        found.put(CloudflareProducts.PAGES, list(optional(a + "/pages/projects", token)));
        JsonNode r2 = optional(a + "/r2/buckets", token);
        found.put(CloudflareProducts.R2, list(r2 == null ? null : r2.get("buckets")));
        found.put(CloudflareProducts.D1, list(optional(a + "/d1/database", token)));
        found.put(CloudflareProducts.KV, list(optional(a + "/storage/kv/namespaces", token)));
        found.values().removeIf(List::isEmpty);
        return found;
    }

    // a resource's name, as shown and ticked: a Worker's id, a KV namespace's title, the others' name
    private static String name(String product, JsonNode resource) {
        return switch (product) {
            case CloudflareProducts.WORKERS -> text(resource, "id");
            case CloudflareProducts.KV -> text(resource, "title");
            default -> text(resource, "name");
        };
    }

    private static Map<String, List<String>> names(Map<String, List<JsonNode>> inventory) {
        Map<String, List<String>> names = new LinkedHashMap<>();
        inventory.forEach((product, resources) -> names.put(product, resources.stream().map(r -> name(product, r)).toList()));
        return names;
    }

    private String accountId(String token) {
        List<JsonNode> accounts = list(get("/accounts", token));
        if (accounts.size() != 1) {
            throw new CloudflareError(403);
        }
        return text(accounts.getFirst(), "id");
    }

    // ------------------------------------------------------------------ inspection

    // What layer 2 found for one product: the worst, and why
    private record Finding(ProductStatus status, Detail detail) {
        static final Finding UP = new Finding(ProductStatus.UP, null);

        Finding worst(Finding other) {
            if (other.status == ProductStatus.DOWN && status != ProductStatus.DOWN) {
                return other;
            }
            return other.status == ProductStatus.WARNING && status == ProductStatus.UP ? other : this;
        }
    }

    @Override
    public Inspection inspect(ProviderConnection connection) {
        String token = connection.credentials() == null ? "" : connection.credentials().strip();
        String accountId = accountId(token);
        Map<String, List<JsonNode>> inventory = inventory(accountId, token);
        Account account = new Account(accountId, token);

        List<ProductReport> products = new ArrayList<>();
        for (CloudflareProducts.Product product : CloudflareProducts.ALL) {
            List<String> chosen = connection.resources().getOrDefault(product.key(), List.of());
            if (chosen.isEmpty()) {
                continue;
            }
            // layer 1, the provider
            Optional<CloudflareStatusPage.Notice> notice = statusPage.notice(product.statusComponent());
            if (notice.isPresent() && notice.get().status() == ProductStatus.DOWN) {
                products.add(report(product, chosen, new Finding(ProductStatus.DOWN,
                        Detail.of("detail.provider-incident", notice.get().description()))));
                continue;
            }
            // a ticked resource the account no longer has
            Map<String, JsonNode> existing = new LinkedHashMap<>();
            inventory.getOrDefault(product.key(), List.of()).forEach(r -> existing.put(name(product.key(), r), r));
            Optional<String> gone = chosen.stream().filter(n -> !existing.containsKey(n)).findFirst();
            if (gone.isPresent()) {
                products.add(report(product, chosen, new Finding(ProductStatus.DOWN,
                        Detail.of("detail.cloudflare-gone", gone.get()))));
                continue;
            }
            // layer 2, the project
            Finding finding = Finding.UP;
            for (String name : chosen) {
                finding = finding.worst(switch (product.key()) {
                    case CloudflareProducts.WORKERS -> worker(name, account);
                    case CloudflareProducts.PAGES -> pages(existing.get(name), account);
                    case CloudflareProducts.D1 -> database(existing.get(name), account);
                    default -> Finding.UP;
                });
            }
            if (product.key().equals(CloudflareProducts.WORKERS)) {
                finding = finding.worst(dailyRequests(account));
            }
            // a notice on the status page is a warning, unless layer 2 found worse
            if (notice.isPresent() && finding.status() == ProductStatus.UP) {
                finding = new Finding(ProductStatus.WARNING, Detail.of("detail.provider-notice", notice.get().description()));
            }
            products.add(report(product, chosen, finding));
        }
        return new Inspection(products);
    }

    private static ProductReport report(CloudflareProducts.Product product, List<String> names, Finding finding) {
        return new ProductReport(product.key(), product.name(), names, finding.status(), finding.detail());
    }

    // What one run reads once for the whole account, on demand
    private final class Account {
        final String id;
        final String token;
        private List<JsonNode> workerDomains;
        private List<JsonNode> zones;
        private final Map<String, List<JsonNode>> routes = new LinkedHashMap<>();
        private final Map<String, JsonNode> zoneById = new LinkedHashMap<>();
        private final Map<String, List<JsonNode>> certificates = new LinkedHashMap<>();
        private Boolean paid;

        Account(String id, String token) {
            this.id = id;
            this.token = token;
        }

        String path(String rest) {
            return "/accounts/" + id + rest;
        }

        List<JsonNode> workerDomains() {
            if (workerDomains == null) {
                workerDomains = list(optional(path("/workers/domains"), token));
            }
            return workerDomains;
        }

        List<JsonNode> zones() {
            if (zones == null) {
                zones = list(optional("/zones?account.id=" + id, token));
            }
            return zones;
        }

        List<JsonNode> routes(String zoneId) {
            return routes.computeIfAbsent(zoneId, z -> list(optional("/zones/" + z + "/workers/routes", token)));
        }

        JsonNode zone(String zoneId) {
            return zoneById.computeIfAbsent(zoneId, z -> {
                JsonNode zone = optional("/zones/" + z, token);
                return zone == null ? JsonNodeHolder.MISSING : zone;
            });
        }

        // null = the token cannot read them
        List<JsonNode> certificates(String zoneId) {
            return certificates.computeIfAbsent(zoneId, z -> {
                JsonNode packs = optional("/zones/" + z + "/ssl/certificate_packs", token);
                return packs == null ? null : list(packs);
            });
        }

        // the Workers paid plan, when the token can see the account's subscriptions; otherwise the free plan
        boolean paid() {
            if (paid == null) {
                paid = false;
                for (JsonNode subscription : list(optional(path("/subscriptions"), token))) {
                    String plan = text(subscription.get("rate_plan"), "id").toLowerCase();
                    if (plan.contains("workers") && plan.contains("paid")) {
                        paid = true;
                    }
                }
            }
            return paid;
        }
    }

    // a missing zone answer, kept so it is not asked again
    private static final class JsonNodeHolder {
        static final JsonNode MISSING = tools.jackson.databind.node.JsonNodeFactory.instance.objectNode();
    }

    private Finding worker(String name, Account account) {
        Finding finding = Finding.UP;
        JsonNode deployments = optional(account.path("/workers/scripts/" + name + "/deployments"), account.token);
        if (deployments != null && list(deployments.get("deployments")).isEmpty()) {
            return new Finding(ProductStatus.DOWN, Detail.of("detail.cloudflare-no-deployment", name));
        }
        // its custom domains: an active zone and certificate
        for (JsonNode domain : account.workerDomains()) {
            if (!name.equals(text(domain, "service"))) {
                continue;
            }
            String hostname = text(domain, "hostname");
            String zoneId = text(domain, "zone_id");
            JsonNode zone = account.zone(zoneId);
            if (zone.has("status") && !"active".equals(text(zone, "status"))) {
                return new Finding(ProductStatus.DOWN, Detail.of("detail.cloudflare-domain-inactive", hostname));
            }
            finding = finding.worst(certificate(hostname, account.certificates(zoneId)));
        }
        // its routes: on an active zone
        for (JsonNode zone : account.zones()) {
            boolean used = account.routes(text(zone, "id")).stream().anyMatch(r -> name.equals(text(r, "script")));
            if (used && !"active".equals(text(zone, "status"))) {
                return new Finding(ProductStatus.DOWN, Detail.of("detail.cloudflare-domain-inactive", text(zone, "name")));
            }
        }
        return finding;
    }

    // The certificate covering a hostname: not active = down; expiring within 14 days = warning. Unreadable: skipped.
    private Finding certificate(String hostname, List<JsonNode> packs) {
        if (packs == null) {
            return Finding.UP;
        }
        for (JsonNode pack : packs) {
            boolean covers = list(pack.get("hosts")).stream().map(JsonNode::asString)
                    .anyMatch(h -> h.equals(hostname) || (h.startsWith("*.") && hostname.endsWith(h.substring(1))));
            if (!covers) {
                continue;
            }
            if (!"active".equals(text(pack, "status"))) {
                return new Finding(ProductStatus.DOWN, Detail.of("detail.cloudflare-certificate", hostname));
            }
            Instant now = clock.instant();
            for (JsonNode certificate : list(pack.get("certificates"))) {
                String expires = text(certificate, "expires_on");
                if (expires.isEmpty()) {
                    continue;
                }
                Instant at = Instant.parse(expires);
                if (at.isBefore(now)) {
                    return new Finding(ProductStatus.DOWN, Detail.of("detail.cloudflare-certificate", hostname));
                }
                if (at.isBefore(now.plus(CERTIFICATE_SOON))) {
                    long days = Duration.between(now, at).toDays();
                    return new Finding(ProductStatus.WARNING,
                            Detail.of("detail.cloudflare-certificate-expiring", hostname, String.valueOf(days)));
                }
            }
            return Finding.UP;
        }
        return Finding.UP;
    }

    // The free plan's daily requests, for the whole account (UTC day). A paid plan has no daily limit.
    private Finding dailyRequests(Account account) {
        if (account.paid()) {
            return Finding.UP;
        }
        Long requests = requestsToday(account);
        if (requests == null) {
            return Finding.UP;
        }
        if (requests >= FREE_DAILY_REQUESTS) {
            return new Finding(ProductStatus.DOWN,
                    Detail.of("detail.cloudflare-limit-reached", String.valueOf(FREE_DAILY_REQUESTS)));
        }
        long percent = requests * 100 / FREE_DAILY_REQUESTS;
        if (percent >= 80) {
            return new Finding(ProductStatus.WARNING, Detail.of("detail.cloudflare-limit-close",
                    String.valueOf(percent), String.valueOf(FREE_DAILY_REQUESTS)));
        }
        return Finding.UP;
    }

    private Long requestsToday(Account account) {
        String today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC).toString();
        Map<String, Object> body = Map.of(
                "query", "query($account: String!, $day: Date!) { viewer { accounts(filter: {accountTag: $account}) {"
                        + " workersInvocationsAdaptive(limit: 10000, filter: {date: $day}) { sum { requests } } } } }",
                "variables", Map.of("account", account.id, "day", today));
        try {
            JsonNode answer = http.post()
                    .uri(URI.create(endpoints.api() + "/graphql"))
                    .headers(h -> h.setBearerAuth(account.token))
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
            if (answer == null || (answer.get("errors") != null && !answer.get("errors").isNull())) {
                return null;
            }
            JsonNode accounts = answer.path("data").path("viewer").path("accounts");
            long sum = 0;
            for (JsonNode a : list(accounts)) {
                for (JsonNode group : list(a.get("workersInvocationsAdaptive"))) {
                    sum += group.path("sum").path("requests").asLong();
                }
            }
            return sum;
        } catch (RuntimeException e) {
            return null;
        }
    }

    // Pages: a production deployment, and its custom domains active
    private Finding pages(JsonNode project, Account account) {
        String name = text(project, "name");
        JsonNode production = project.get("canonical_deployment");
        if (production == null || production.isNull()) {
            return new Finding(ProductStatus.DOWN, Detail.of("detail.cloudflare-no-deployment", name));
        }
        for (JsonNode domain : list(optional(account.path("/pages/projects/" + name + "/domains"), account.token))) {
            if (!"active".equals(text(domain, "status"))) {
                return new Finding(ProductStatus.DOWN, Detail.of("detail.cloudflare-domain-inactive", text(domain, "name")));
            }
        }
        return Finding.UP;
    }

    // D1: the database's size against its limit (full = writes fail)
    private Finding database(JsonNode database, Account account) {
        String name = text(database, "name");
        JsonNode size = database.get("file_size");
        if (size == null || size.isNull()) {
            return Finding.UP;
        }
        long limit = account.paid() ? D1_PAID_BYTES : D1_FREE_BYTES;
        long bytes = size.asLong();
        if (bytes >= limit) {
            return new Finding(ProductStatus.DOWN, Detail.of("detail.cloudflare-database-full", name));
        }
        long percent = bytes * 100 / limit;
        if (percent >= 80) {
            return new Finding(ProductStatus.WARNING, Detail.of("detail.cloudflare-database-close", name, String.valueOf(percent)));
        }
        return Finding.UP;
    }

    // ------------------------------------------------------------------ HTTP

    // GET on Cloudflare's API with the token; the "result" of its envelope
    private JsonNode get(String path, String token) {
        try {
            JsonNode body = http.get()
                    .uri(URI.create(endpoints.api() + path))
                    .headers(h -> h.setBearerAuth(token))
                    .retrieve()
                    .body(JsonNode.class);
            JsonNode result = body == null ? null : body.get("result");
            if (body != null && body.get("success") != null && !body.get("success").asBoolean()) {
                throw new CloudflareError(200);
            }
            return result;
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
