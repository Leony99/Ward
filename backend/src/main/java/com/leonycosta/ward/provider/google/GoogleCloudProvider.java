package com.leonycosta.ward.provider.google;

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
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.Signature;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

// Google Cloud, connected with a read-only service account key that the person creates in their own project (Leony:
// no link between Ward's infrastructure and the projects people register).
//
//   validate: the key's shape and token address (GoogleKey) → a token → its permissions (testIamPermissions, on the
//             Cloud Resource Manager API, which must be on): all the needed ones, none of the forbidden ones (writing,
//             access control, reading people's data) → the Cloud Asset API answers → the Cloud Billing API answers.
//   inspect:  a token (reused while it lasts) → the products of the project, and the regions of their resources, from
//             Cloud Asset Inventory → for each product, in this order:
//               layer 1, the provider: an open incident on Google's public status page for this product, in one of
//                        its regions (GoogleStatusPage): a disruption or outage = down, and layer 2 is not read; an
//                        informative one = a warning, unless layer 2 finds worse;
//               layer 2, the project:  billing off = every product down; then the resource's own state where Google
//                        gives one (Cloud Run services ready — ready but with a failed newest revision = a warning —,
//                        Scheduler jobs' last run, the services functions run on). A product without its own state
//                        (Storage, Secret Manager…) is up by being in the inventory with billing on.
//             A function (2nd gen) runs on a Cloud Run service of the same name: that service shows only under Cloud
//             Functions, whose status is its own.
//   The app's own code is not checked (Leony's call): an error there keeps a revision from getting ready, which
//   layer 2 shows.
//
// The token is the OAuth 2.0 service-account flow done by hand: a JWT signed with the key (RS256) exchanged at the
// key's token_uri, which GoogleKey only accepts when it is Google's. Scope: cloud-platform, because the Cloud Asset
// API accepts no narrower one (cloud-platform.read-only gets 403 "insufficient authentication scopes"). What the key
// can do is limited by its roles, which validate checks: a key that can write is refused.
// The key is never logged and never part of an error message.
@Component
public class GoogleCloudProvider implements Provider {

    static final String SCOPE = "https://www.googleapis.com/auth/cloud-platform";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    // what Ward needs, and the role that gives it (shown when it is missing)
    static final Map<String, String> REQUIRED = new LinkedHashMap<>();

    static {
        REQUIRED.put("cloudasset.assets.searchAllResources", "Cloud Asset Viewer");
        REQUIRED.put("run.services.get", "Cloud Run Viewer");
        REQUIRED.put("run.services.list", "Cloud Run Viewer");
        REQUIRED.put("cloudscheduler.jobs.get", "Cloud Scheduler Viewer");
        REQUIRED.put("cloudscheduler.jobs.list", "Cloud Scheduler Viewer");
        // to read whether billing is on (Cloud Billing's billingInfo asks for it)
        REQUIRED.put("resourcemanager.projects.get", "Browser");
    }

    // what a key given to Ward must not be able to do: change or delete things, control access, or read people's
    // data (secret values, stored files)
    static final List<String> FORBIDDEN = List.of(
            "run.services.create", "run.services.update", "run.services.delete",
            "cloudscheduler.jobs.update", "cloudscheduler.jobs.delete", "cloudscheduler.jobs.run",
            "storage.buckets.delete", "storage.objects.create", "storage.objects.delete",
            "compute.instances.delete", "cloudsql.instances.update", "cloudsql.instances.delete",
            "artifactregistry.repositories.delete", "resourcemanager.projects.delete",
            "resourcemanager.projects.setIamPolicy", "iam.serviceAccountKeys.create", "iam.serviceAccounts.actAs",
            "iam.roles.create", "secretmanager.versions.access", "storage.objects.get");

    private record Token(String value, Instant expiresAt) {
    }

    // Google's error answer, reduced to what Ward shows: the status, the message and the reason (e.g. SERVICE_DISABLED)
    static final class GoogleError extends RuntimeException {

        final int status;
        final String reason;

        GoogleError(int status, String message, String reason) {
            super(status + " " + message);
            this.status = status;
            this.reason = reason;
        }
    }

    private final GoogleEndpoints endpoints;
    private final RestClient http;
    private final Clock clock;
    private final GoogleStatusPage statusPage;
    // by a hash of the key (never the key itself), so a replaced key gets a new token
    private final Map<String, Token> tokens = new ConcurrentHashMap<>();

    @Autowired
    public GoogleCloudProvider(@Value("${ward.google.token-uri}") String tokenUri,
                               @Value("${ward.google.resource-manager-url}") String resourceManager,
                               @Value("${ward.google.asset-url}") String asset,
                               @Value("${ward.google.run-url}") String run,
                               @Value("${ward.google.scheduler-url}") String scheduler,
                               @Value("${ward.google.billing-url}") String billing,
                               @Value("${ward.google.status-url}") String status,
                               RestClient.Builder http, Clock clock) {
        this(new GoogleEndpoints(tokenUri, resourceManager, asset, run, scheduler, billing, status), http, clock);
    }

    GoogleCloudProvider(GoogleEndpoints endpoints, RestClient.Builder http, Clock clock) {
        this.endpoints = endpoints;
        this.http = http.requestFactory(HttpClients.withTimeout(TIMEOUT)).build();
        this.clock = clock;
        this.statusPage = new GoogleStatusPage(endpoints.statusPage(), this.http, clock);
    }

    @Override
    public String key() {
        return "google-cloud";
    }

    @Override
    public String name() {
        return "Google Cloud";
    }

    @Override
    public ConnectionForm connectionForm() {
        return ConnectionForm.READ_ONLY_KEY;
    }

    @Override
    public Catalog catalog() {
        return GoogleProducts.catalog();
    }

    // ------------------------------------------------------------------ validate

    @Override
    public Validation validate(String credentials) {
        GoogleKey key;
        String token;
        try {
            key = GoogleKey.parse(credentials, endpoints.tokenUri());
            token = token(key, credentials);
        } catch (GoogleKey.Problem p) {
            return Validation.problem(p.detail);
        }

        List<Detail> problems = new ArrayList<>();
        Set<String> granted;
        try {
            granted = granted(key, token);
        } catch (GoogleError e) {
            return Validation.problem("SERVICE_DISABLED".equals(e.reason)
                    ? Detail.of("key.resource-manager-off", key.projectId())
                    : Detail.of("key.refused", e.getMessage()));
        }
        REQUIRED.forEach((permission, role) -> {
            if (!granted.contains(permission)) {
                problems.add(Detail.of("key.missing", permission, role));
            }
        });
        List<String> tooMuch = FORBIDDEN.stream().filter(granted::contains).toList();
        if (!tooMuch.isEmpty()) {
            problems.add(Detail.of("key.too-much", String.join(", ", tooMuch)));
        }
        if (!problems.isEmpty()) {
            return new Validation(null, problems);
        }

        try {
            search(key, token, 1, null);
        } catch (GoogleError e) {
            return Validation.problem("SERVICE_DISABLED".equals(e.reason)
                    ? Detail.of("key.asset-api-off", key.projectId())
                    : Detail.of("key.refused", e.getMessage()));
        }
        try {
            billingOn(key, token);
        } catch (GoogleError e) {
            return Validation.problem("SERVICE_DISABLED".equals(e.reason)
                    ? Detail.of("key.billing-api-off", key.projectId())
                    : Detail.of("key.refused", e.getMessage()));
        }
        return Validation.ok(key.account());
    }

    // The permissions this key has in its project, among the needed and the forbidden ones
    private Set<String> granted(GoogleKey key, String token) {
        List<String> asked = new ArrayList<>(REQUIRED.keySet());
        asked.addAll(FORBIDDEN);
        JsonNode answer = call(() -> http.post()
                .uri(endpoints.resourceManager() + "/v1/projects/{p}:testIamPermissions", key.projectId())
                .headers(h -> h.setBearerAuth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("permissions", asked))
                .retrieve()
                .body(JsonNode.class));
        Set<String> granted = new java.util.HashSet<>();
        JsonNode list = answer == null ? null : answer.get("permissions");
        if (list != null) {
            list.forEach(p -> granted.add(p.asString()));
        }
        return granted;
    }

    // ------------------------------------------------------------------ inspect

    @Override
    public Inspection inspect(ProviderConnection connection) {
        GoogleKey key;
        String token;
        try {
            key = GoogleKey.parse(connection.credentials(), endpoints.tokenUri());
            token = token(key, connection.credentials());
        } catch (GoogleKey.Problem p) {
            throw new IllegalStateException(String.join(" ", p.detail.code(), String.join(" ", p.detail.args())));
        }

        // every page of the inventory, grouped by product, with the region of each resource
        Map<String, List<String>> pathsByType = new LinkedHashMap<>();
        Map<String, String> locations = new java.util.HashMap<>();
        // the resources Google labels as its own (goog-managed-by…): background, whatever their name
        java.util.Set<String> googleManaged = new java.util.HashSet<>();
        String page = null;
        do {
            JsonNode answer = search(key, token, 500, page);
            JsonNode results = answer.get("results");
            if (results != null) {
                results.forEach(r -> {
                    String path = path(r.get("name").asString());
                    pathsByType.computeIfAbsent(r.get("assetType").asString(), t -> new ArrayList<>()).add(path);
                    locations.put(path, r.get("location") == null ? "global" : r.get("location").asString());
                    JsonNode labels = r.get("labels");
                    if (labels != null && labels.propertyNames().stream().anyMatch(l -> l.startsWith("goog-managed-by"))) {
                        googleManaged.add(path);
                    }
                });
            }
            JsonNode next = answer.get("nextPageToken");
            page = next == null || next.asString().isBlank() ? null : next.asString();
        } while (page != null);

        // the Cloud Run services that are functions: same location and name as a function
        List<String> functions = GoogleProducts.ALL.stream()
                .filter(p -> p.key().equals(GoogleProducts.CLOUD_FUNCTIONS))
                .flatMap(p -> p.assetTypes().stream())
                .flatMap(t -> pathsByType.getOrDefault(t, List.of()).stream())
                .toList();
        List<String> services = pathsByType.getOrDefault("run.googleapis.com/Service", List.of());
        List<String> functionServices = functions.stream()
                .map(f -> f.replace("/functions/", "/services/"))
                .filter(services::contains)
                .toList();

        // billing is read once, and only if some product gets past layer 1
        Boolean billing = null;
        List<ProductReport> products = new ArrayList<>();
        for (GoogleProducts.Product product : GoogleProducts.ALL) {
            List<String> paths = product.assetTypes().stream()
                    .flatMap(t -> pathsByType.getOrDefault(t, List.of()).stream())
                    .filter(path -> !product.key().equals(GoogleProducts.CLOUD_RUN) || !functionServices.contains(path))
                    .toList();
            if (paths.isEmpty()) {
                continue;
            }
            List<String> names = paths.stream().map(GoogleCloudProvider::lastSegment).toList();
            // background: every resource is Google's own (by its name or its label), never by the type alone
            boolean background = paths.stream()
                    .allMatch(path -> googleManaged.contains(path) || product.isBackgroundName(lastSegment(path)));

            // layer 1: the provider
            List<String> where = paths.stream().map(locations::get).toList();
            var incident = statusPage.incident(product.statusTitle(), where);
            if (incident.isPresent() && incident.get().outage()) {
                products.add(new ProductReport(product.key(), product.name(), names, ProductStatus.DOWN,
                        Detail.of("detail.provider-incident", incident.get().description()), background));
                continue;
            }

            // layer 2: the project
            if (billing == null) {
                billing = billingOn(key, token);
            }
            if (!billing) {
                products.add(new ProductReport(product.key(), product.name(), names, ProductStatus.DOWN,
                        Detail.of("detail.billing-off"), background));
                continue;
            }
            ProductReport report = switch (product.key()) {
                case GoogleProducts.CLOUD_RUN -> cloudRun(product, paths, names, token);
                case GoogleProducts.CLOUD_FUNCTIONS -> functionServices.isEmpty()
                        ? up(product, names)
                        : cloudRun(product, functionServices, names, token);
                case GoogleProducts.CLOUD_SCHEDULER -> scheduler(product, paths, names, token);
                default -> up(product, names);
            };
            // a notice on the status page (an informative incident) is a warning, unless layer 2 found worse
            if (incident.isPresent() && report.status() == ProductStatus.UP) {
                report = new ProductReport(product.key(), product.name(), names, ProductStatus.WARNING,
                        Detail.of("detail.provider-notice", incident.get().description()));
            }
            products.add(report.asBackground(background));
        }

        // the types the catalog does not know (and does not ignore): layer 1 unknown, up while they exist (billing off
        // still says so); background only when Google labels all their resources as its own
        java.util.Set<String> known = new java.util.HashSet<>(GoogleProducts.assetTypes());
        List<String> others = pathsByType.keySet().stream()
                .filter(t -> !known.contains(t) && !GoogleProducts.IGNORED.contains(t))
                .sorted(java.util.Comparator.comparing(GoogleProducts::otherName))
                .toList();
        for (String type : others) {
            List<String> names = pathsByType.get(type).stream().map(GoogleCloudProvider::lastSegment).toList();
            boolean background = pathsByType.get(type).stream().allMatch(googleManaged::contains);
            if (billing == null) {
                billing = billingOn(key, token);
            }
            products.add(new ProductReport(GoogleProducts.otherKey(type), GoogleProducts.otherName(type), names,
                    billing ? ProductStatus.UP : ProductStatus.DOWN, billing ? null : Detail.of("detail.billing-off"), background));
        }
        return new Inspection(products);
    }

    // A product without a state of its own: in the inventory, no incident, billing on
    private static ProductReport up(GoogleProducts.Product product, List<String> names) {
        return new ProductReport(product.key(), product.name(), names, ProductStatus.UP, null);
    }

    // Whether the project's billing is on (Cloud Billing's billingInfo; proto3 JSON leaves a false out). Off = Google
    // stops the project's paid services.
    private boolean billingOn(GoogleKey key, String token) {
        JsonNode info = get(endpoints.billing() + "/v1/projects/" + key.projectId() + "/billingInfo", token);
        JsonNode enabled = info.get("billingEnabled");
        return enabled != null && enabled.asBoolean();
    }

    // Each service: its Ready condition. One not ready = the product is down (the detail names the first one). Ready
    // but its newest revision failed (an older one still serves, not mid-deploy) = a warning.
    // Also the status of Cloud Functions, from the services their functions run on.
    private ProductReport cloudRun(GoogleProducts.Product product, List<String> paths, List<String> names, String token) {
        String revision = null;
        Detail warning = null;
        for (String path : paths) {
            JsonNode service = get(endpoints.run() + "/v2/" + path, token);
            JsonNode condition = service.get("terminalCondition");
            String state = condition == null || condition.get("state") == null ? "" : condition.get("state").asString();
            if (!"CONDITION_SUCCEEDED".equals(state)) {
                String message = condition == null || condition.get("message") == null ? state : condition.get("message").asString();
                return new ProductReport(product.key(), product.name(), names, ProductStatus.DOWN,
                        Detail.of("detail.run-not-ready", lastSegment(path), message));
            }
            JsonNode ready = service.get("latestReadyRevision");
            JsonNode created = service.get("latestCreatedRevision");
            JsonNode reconciling = service.get("reconciling");
            revision = ready == null ? null : lastSegment(ready.asString());
            boolean deploying = reconciling != null && reconciling.asBoolean();
            if (warning == null && !deploying && ready != null && created != null
                    && !created.asString().equals(ready.asString())) {
                warning = Detail.of("detail.run-revision-failed", lastSegment(path), lastSegment(created.asString()));
            }
        }
        if (warning != null) {
            return new ProductReport(product.key(), product.name(), names, ProductStatus.WARNING, warning);
        }
        Detail detail = paths.size() == 1 && revision != null ? Detail.of("detail.run-revision", revision) : null;
        return new ProductReport(product.key(), product.name(), names, ProductStatus.UP, detail);
    }

    // Each job: its last attempt (a status code other than 0 = it failed). A paused job is fine, and said.
    private ProductReport scheduler(GoogleProducts.Product product, List<String> paths, List<String> names, String token) {
        Detail detail = null;
        for (String path : paths) {
            JsonNode job = get(endpoints.scheduler() + "/v1/" + path, token);
            JsonNode status = job.get("status");
            int code = status == null || status.get("code") == null ? 0 : status.get("code").asInt();
            if (code != 0) {
                return new ProductReport(product.key(), product.name(), names, ProductStatus.DOWN,
                        Detail.of("detail.job-failed", lastSegment(path), String.valueOf(code)));
            }
            if (detail == null && job.get("state") != null && "PAUSED".equals(job.get("state").asString())) {
                detail = Detail.of("detail.job-paused", lastSegment(path));
            }
        }
        return new ProductReport(product.key(), product.name(), names, ProductStatus.UP, detail);
    }

    // ------------------------------------------------------------------ Google calls

    private JsonNode search(GoogleKey key, String token, int pageSize, String pageToken) {
        UriComponentsBuilder uri = UriComponentsBuilder
                .fromUriString(endpoints.asset() + "/v1/projects/" + key.projectId() + ":searchAllResources")
                .queryParam("pageSize", pageSize);
        // no type filter: every resource of the project, so nothing it uses goes unwatched (the catalog names and
        // classifies them; unknown types show as background)
        if (pageToken != null) {
            uri.queryParam("pageToken", pageToken);
        }
        String url = uri.build().toUriString();
        return get(url, token);
    }

    private JsonNode get(String url, String token) {
        JsonNode body = call(() -> http.get()
                .uri(java.net.URI.create(url))
                .headers(h -> h.setBearerAuth(token))
                .retrieve()
                .body(JsonNode.class));
        return body == null ? JSON.createObjectNode() : body;
    }

    // A call whose error becomes a GoogleError with Google's message and reason
    private static JsonNode call(java.util.function.Supplier<JsonNode> request) {
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            throw googleError(e.getStatusCode().value(), e.getResponseBodyAsString(StandardCharsets.UTF_8));
        }
    }

    private static GoogleError googleError(int status, String body) {
        String message = "error";
        String reason = null;
        try {
            JsonNode error = JSON.readTree(body).get("error");
            if (error != null && error.isObject()) {
                message = error.get("message") == null ? message : error.get("message").asString();
                JsonNode details = error.get("details");
                if (details != null) {
                    for (JsonNode d : details) {
                        if (d.get("reason") != null) {
                            reason = d.get("reason").asString();
                        }
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // not JSON: the status is enough
        }
        return new GoogleError(status, message, reason);
    }

    // ------------------------------------------------------------------ the token

    private String token(GoogleKey key, String credentials) {
        String id = sha256(credentials);
        Token cached = tokens.get(id);
        Instant now = clock.instant();
        if (cached != null && cached.expiresAt().minusSeconds(60).isAfter(now)) {
            return cached.value();
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "urn:ietf:params:oauth:grant-type:jwt-bearer");
        form.add("assertion", jwt(key, now));
        JsonNode answer;
        try {
            answer = http.post()
                    .uri(java.net.URI.create(key.tokenUri()))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException e) {
            throw new GoogleKey.Problem(Detail.of("key.refused", tokenError(e.getResponseBodyAsString(StandardCharsets.UTF_8))));
        }
        if (answer == null || answer.get("access_token") == null) {
            throw new GoogleKey.Problem(Detail.of("key.refused", "no token"));
        }
        long seconds = answer.get("expires_in") == null ? 3600 : answer.get("expires_in").asLong();
        Token token = new Token(answer.get("access_token").asString(), now.plusSeconds(seconds));
        tokens.put(id, token);
        return token.value();
    }

    private static String tokenError(String body) {
        try {
            JsonNode json = JSON.readTree(body);
            JsonNode description = json.get("error_description");
            if (description != null) {
                return description.asString();
            }
            return json.get("error") == null ? "refused" : json.get("error").asString();
        } catch (RuntimeException e) {
            return "refused";
        }
    }

    // A JWT signed with the key: {iss: the account, scope: cloud-platform, aud: the token address, iat, exp = iat + 1 h}
    private static String jwt(GoogleKey key, Instant now) {
        try {
            Base64.Encoder base64 = Base64.getUrlEncoder().withoutPadding();
            String header = base64.encodeToString("{\"alg\":\"RS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
            Map<String, Object> claims = new LinkedHashMap<>();
            claims.put("iss", key.clientEmail());
            claims.put("scope", SCOPE);
            claims.put("aud", key.tokenUri());
            claims.put("iat", now.getEpochSecond());
            claims.put("exp", now.getEpochSecond() + 3600);
            String payload = base64.encodeToString(JSON.writeValueAsBytes(claims));
            Signature rsa = Signature.getInstance("SHA256withRSA");
            rsa.initSign(key.privateKey());
            rsa.update((header + "." + payload).getBytes(StandardCharsets.US_ASCII));
            return header + "." + payload + "." + base64.encodeToString(rsa.sign());
        } catch (java.security.GeneralSecurityException e) {
            throw new GoogleKey.Problem(Detail.of("key.invalid"));
        }
    }

    // ------------------------------------------------------------------ small helpers

    // "//run.googleapis.com/projects/p/locations/l/services/s" → "projects/p/locations/l/services/s"
    private static String path(String assetName) {
        String withoutPrefix = assetName.startsWith("//") ? assetName.substring(2) : assetName;
        int slash = withoutPrefix.indexOf('/');
        return slash < 0 ? withoutPrefix : withoutPrefix.substring(slash + 1);
    }

    private static String lastSegment(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public String toString() {
        return "GoogleCloudProvider";
    }
}
