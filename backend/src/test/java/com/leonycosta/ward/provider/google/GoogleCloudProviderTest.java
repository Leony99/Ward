package com.leonycosta.ward.provider.google;

import com.leonycosta.ward.provider.Detail;
import com.leonycosta.ward.provider.Inspection;
import com.leonycosta.ward.provider.ProductReport;
import com.leonycosta.ward.provider.ProductStatus;
import com.leonycosta.ward.provider.ProviderConnection;
import com.leonycosta.ward.provider.Validation;
import mockwebserver3.Dispatcher;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Google Cloud against a fake Google (MockWebServer): the key is checked (shape, the token address, the token, the
// permissions, the Cloud Asset and Cloud Billing APIs) and the products are read: inventory pages, then layer 1 (the
// public status page's incidents) and layer 2 (billing, Cloud Run and Scheduler statuses).
// The test key is a real RSA key made here, so the token request carries a real signed JWT.
class GoogleCloudProviderTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String PROJECT = "pack-prod";
    private static final String EMAIL = "ward-reader@pack-prod.iam.gserviceaccount.com";
    private static final List<String> READ_ONLY = List.of("cloudasset.assets.searchAllResources", "run.services.get",
            "run.services.list", "cloudscheduler.jobs.get", "cloudscheduler.jobs.list", "resourcemanager.projects.get");

    private MockWebServer google;
    private KeyPair keys;
    private GoogleCloudProvider provider;

    // what the fake Google answers; each test changes what it needs
    private volatile List<String> granted = READ_ONLY;
    private volatile String tokenError;
    private volatile boolean assetApiOff;
    private volatile boolean resourceManagerOff;
    private volatile int forbiddenStatus;
    private volatile boolean billingApiOff;
    private volatile boolean billingEnabled = true;
    private volatile String incidents = "[]";
    // the asset types the last inventory search asked for (empty = every type)
    private volatile List<String> searchedTypes = List.of();
    private volatile int statusPageCode = 200;
    private final Map<String, String> assetPages = new ConcurrentHashMap<>();
    private final Map<String, String> resources = new ConcurrentHashMap<>();
    private final AtomicInteger tokenCalls = new AtomicInteger();
    private final AtomicInteger statusPageCalls = new AtomicInteger();
    private final List<String> assertions = new CopyOnWriteArrayList<>();

    @BeforeEach
    void start() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        keys = generator.generateKeyPair();
        google = new MockWebServer();
        google.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                return answer(request);
            }
        });
        google.start();
        String base = google.url("").toString().replaceAll("/$", "");
        provider = new GoogleCloudProvider(
                new GoogleEndpoints(base + "/token", base, base, base, base, base, base), RestClient.builder(), Clock.systemUTC());
        assetPages.put("", page(null, asset("run.googleapis.com/Service", "run.googleapis.com", "services", "pack-api")));
    }

    @AfterEach
    void stop() {
        google.close();
    }

    // ------------------------------------------------------------------ the fake Google

    private MockResponse answer(RecordedRequest request) {
        String path = request.getUrl().encodedPath();
        if (path.equals("/token")) {
            tokenCalls.incrementAndGet();
            assertions.add(request.getBody().utf8());
            return tokenError != null
                    ? json(400, "{\"error\":\"invalid_grant\",\"error_description\":\"" + tokenError + "\"}")
                    : json(200, "{\"access_token\":\"t-1\",\"expires_in\":3599,\"token_type\":\"Bearer\"}");
        }
        if (path.equals("/incidents.json")) {
            // public: no token
            statusPageCalls.incrementAndGet();
            return json(statusPageCode, statusPageCode == 200 ? incidents : "oops");
        }
        if (!"Bearer t-1".equals(request.getHeaders().get("Authorization"))) {
            return json(401, error(401, "no token", "UNAUTHENTICATED"));
        }
        if (forbiddenStatus != 0 && !path.contains("testIamPermissions")) {
            return json(forbiddenStatus, error(forbiddenStatus, "Permission denied on resource", "PERMISSION_DENIED"));
        }
        if (path.equals("/v1/projects/" + PROJECT + ":testIamPermissions")) {
            if (resourceManagerOff) {
                return json(403, "{\"error\":{\"code\":403,\"message\":\"Cloud Resource Manager API has not been used\","
                        + "\"status\":\"PERMISSION_DENIED\",\"details\":[{\"@type\":\"type.googleapis.com/"
                        + "google.rpc.ErrorInfo\",\"reason\":\"SERVICE_DISABLED\"}]}}");
            }
            JsonNode asked = JSON.readTree(request.getBody().utf8()).get("permissions");
            List<String> answer = new ArrayList<>();
            asked.forEach(p -> {
                if (granted.contains(p.asString())) {
                    answer.add(p.asString());
                }
            });
            return json(200, JSON.writeValueAsString(Map.of("permissions", answer)));
        }
        if (path.equals("/v1/projects/" + PROJECT + ":searchAllResources")) {
            if (assetApiOff) {
                return json(403, "{\"error\":{\"code\":403,\"message\":\"Cloud Asset API has not been used\","
                        + "\"status\":\"PERMISSION_DENIED\",\"details\":[{\"@type\":\"type.googleapis.com/"
                        + "google.rpc.ErrorInfo\",\"reason\":\"SERVICE_DISABLED\"}]}}");
            }
            String token = request.getUrl().queryParameter("pageToken");
            searchedTypes = request.getUrl().queryParameterValues("assetTypes").stream().filter(t -> t != null).toList();
            return json(200, assetPages.getOrDefault(token == null ? "" : token, page(null)));
        }
        if (path.equals("/v1/projects/" + PROJECT + "/billingInfo")) {
            if (billingApiOff) {
                return json(403, "{\"error\":{\"code\":403,\"message\":\"Cloud Billing API has not been used\","
                        + "\"status\":\"PERMISSION_DENIED\",\"details\":[{\"@type\":\"type.googleapis.com/"
                        + "google.rpc.ErrorInfo\",\"reason\":\"SERVICE_DISABLED\"}]}}");
            }
            // proto3 JSON leaves false out
            return json(200, "{\"name\":\"projects/" + PROJECT + "/billingInfo\",\"projectId\":\"" + PROJECT + "\""
                    + (billingEnabled ? ",\"billingEnabled\":true" : "") + "}");
        }
        String body = resources.get(path);
        return body != null ? json(200, body) : json(404, error(404, "not found", "NOT_FOUND"));
    }

    private static MockResponse json(int code, String body) {
        return new MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build();
    }

    private static String error(int code, String message, String status) {
        return "{\"error\":{\"code\":" + code + ",\"message\":\"" + message + "\",\"status\":\"" + status + "\"}}";
    }

    private static String asset(String type, String host, String collection, String name) {
        return "{\"name\":\"//" + host + "/projects/" + PROJECT + "/locations/us-central1/" + collection + "/" + name
                + "\",\"assetType\":\"" + type + "\",\"location\":\"us-central1\"}";
    }

    // a resource with labels, e.g. {"goog-managed-by":"cloudfunctions"}
    private static String asset(String type, String host, String collection, String name, String labels) {
        String plain = asset(type, host, collection, name);
        return plain.substring(0, plain.length() - 1) + ",\"labels\":" + labels + "}";
    }

    private static String page(String next, String... results) {
        return "{\"results\":[" + String.join(",", results) + "]" + (next == null ? "" : ",\"nextPageToken\":\"" + next + "\"") + "}";
    }

    // An incident of the status page, as Google writes it (end null = still open)
    private static String incident(String product, String impact, String end, String... locations) {
        StringBuilder where = new StringBuilder();
        for (String l : locations) {
            where.append(where.isEmpty() ? "" : ",").append("{\"title\":\"").append(l).append("\",\"id\":\"").append(l).append("\"}");
        }
        return "{\"id\":\"i-1\",\"begin\":\"2026-11-25T10:00:00+00:00\",\"end\":" + (end == null ? "null" : "\"" + end + "\"")
                + ",\"external_desc\":\"" + product + " is failing\",\"status_impact\":\"" + impact + "\","
                + "\"affected_products\":[{\"title\":\"" + product + "\",\"id\":\"x\"}],"
                + "\"currently_affected_locations\":[" + where + "],\"previously_affected_locations\":[]}";
    }

    private void service(String name, String state, String message) {
        resources.put("/v2/projects/" + PROJECT + "/locations/us-central1/services/" + name,
                "{\"terminalCondition\":{\"type\":\"Ready\",\"state\":\"" + state + "\",\"message\":\"" + message + "\"},"
                        + "\"latestReadyRevision\":\"projects/" + PROJECT + "/locations/us-central1/services/" + name
                        + "/revisions/" + name + "-00042-abc\"}");
    }

    // A ready service whose newest revision is not the one serving (failed, or still deploying when reconciling)
    private void serviceWithNewRevision(String name, String created, boolean reconciling) {
        String base = "projects/" + PROJECT + "/locations/us-central1/services/" + name + "/revisions/";
        resources.put("/v2/projects/" + PROJECT + "/locations/us-central1/services/" + name,
                "{\"terminalCondition\":{\"type\":\"Ready\",\"state\":\"CONDITION_SUCCEEDED\",\"message\":\"\"},"
                        + "\"reconciling\":" + reconciling + ","
                        + "\"latestCreatedRevision\":\"" + base + created + "\","
                        + "\"latestReadyRevision\":\"" + base + name + "-00042-abc\"}");
    }

    private void job(String name, String state, Integer code) {
        resources.put("/v1/projects/" + PROJECT + "/locations/us-central1/jobs/" + name,
                "{\"state\":\"" + state + "\"" + (code == null ? "" : ",\"status\":{\"code\":" + code + "}") + "}");
    }

    // ------------------------------------------------------------------ the key

    private String key() {
        return key(google.url("/token").toString());
    }

    private String key(String tokenUri) {
        String pem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(keys.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\n";
        return JSON.writeValueAsString(Map.of("type", "service_account", "project_id", PROJECT,
                "private_key_id", "abc", "private_key", pem, "client_email", EMAIL, "token_uri", tokenUri));
    }

    private List<String> codes(Validation v) {
        return v.problems().stream().map(Detail::code).toList();
    }

    // ------------------------------------------------------------------ validation

    @Test
    void aReadOnlyKeyIsAcceptedWithItsAccount() {
        Validation v = provider.validate(key());

        assertThat(v.valid()).isTrue();
        assertThat(v.account()).isEqualTo(PROJECT + " · " + EMAIL);
    }

    @Test
    void theTokenRequestIsASignedJwtWithTheReadOnlyScope() throws Exception {
        provider.validate(key());

        String form = java.net.URLDecoder.decode(assertions.getFirst(), StandardCharsets.UTF_8);
        assertThat(form).contains("grant_type=urn:ietf:params:oauth:grant-type:jwt-bearer");
        String jwt = form.substring(form.indexOf("assertion=") + "assertion=".length()).split("&")[0];
        String[] parts = jwt.split("\\.");
        JsonNode claims = JSON.readTree(Base64.getUrlDecoder().decode(parts[1]));
        assertThat(claims.get("iss").asString()).isEqualTo(EMAIL);
        assertThat(claims.get("scope").asString()).isEqualTo("https://www.googleapis.com/auth/cloud-platform");
        Signature rsa = Signature.getInstance("SHA256withRSA");
        rsa.initVerify(keys.getPublic());
        rsa.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        assertThat(rsa.verify(Base64.getUrlDecoder().decode(parts[2]))).isTrue();
    }

    @Test
    void somethingThatIsNotAServiceAccountKeyIsRefused() {
        assertThat(codes(provider.validate("not json"))).containsExactly("key.invalid");
        assertThat(codes(provider.validate("{\"type\":\"authorized_user\"}"))).containsExactly("key.invalid");
        assertThat(codes(provider.validate("x".repeat(20_000)))).containsExactly("key.invalid");
    }

    @Test
    void aKeyThatSendsTheTokenRequestElsewhereIsRefusedWithoutCallingIt() {
        Validation v = provider.validate(key("https://evil.example/token"));

        assertThat(codes(v)).containsExactly("key.token-uri");
        assertThat(tokenCalls.get()).isZero();
    }

    @Test
    void aKeyGoogleRefusesSaysWhy() {
        tokenError = "Invalid JWT Signature.";

        Validation v = provider.validate(key());

        assertThat(codes(v)).containsExactly("key.refused");
        assertThat(v.problems().getFirst().args()).containsExactly("Invalid JWT Signature.");
    }

    @Test
    void aMissingRoleIsNamed() {
        granted = List.of("cloudasset.assets.searchAllResources", "run.services.get", "run.services.list");

        Validation v = provider.validate(key());

        assertThat(codes(v)).containsOnly("key.missing");
        assertThat(v.problems()).extracting(p -> p.args().get(1)).containsOnly("Cloud Scheduler Viewer", "Browser");
    }

    @Test
    void aKeyThatCanDoMoreThanReadIsRefused() {
        List<String> owner = new ArrayList<>(READ_ONLY);
        owner.addAll(List.of("run.services.delete", "resourcemanager.projects.setIamPolicy",
                "secretmanager.versions.access"));
        granted = owner;

        Validation v = provider.validate(key());

        assertThat(codes(v)).containsExactly("key.too-much");
        assertThat(v.problems().getFirst().args().getFirst())
                .contains("run.services.delete", "resourcemanager.projects.setIamPolicy", "secretmanager.versions.access");
    }

    @Test
    void theCloudAssetApiMustBeOn() {
        assetApiOff = true;

        Validation v = provider.validate(key());

        assertThat(codes(v)).containsExactly("key.asset-api-off");
        assertThat(v.problems().getFirst().args()).containsExactly(PROJECT);
    }

    @Test
    void theCloudResourceManagerApiMustBeOn() {
        resourceManagerOff = true;

        Validation v = provider.validate(key());

        assertThat(codes(v)).containsExactly("key.resource-manager-off");
        assertThat(v.problems().getFirst().args()).containsExactly(PROJECT);
    }

    @Test
    void theKeyIdShownInTheConsoleIsRecognized() {
        Validation v = provider.validate("  0123456789abcdef0123456789abcdef01234567 \n");

        assertThat(codes(v)).containsExactly("key.key-id");
        assertThat(tokenCalls.get()).isZero();
    }

    // ------------------------------------------------------------------ reading

    private Inspection inspect() {
        return provider.inspect(new ProviderConnection(UUID.randomUUID(), UUID.randomUUID(), "google-cloud", key()));
    }

    private static ProductReport product(Inspection i, String key) {
        return i.products().stream().filter(p -> p.product().equals(key)).findFirst().orElseThrow();
    }

    @Test
    void productsAreGroupedInOrderWithTheirResources() {
        assetPages.put("", page("p2",
                asset("storage.googleapis.com/Bucket", "storage.googleapis.com", "buckets", "pack-fotos"),
                asset("cloudscheduler.googleapis.com/Job", "cloudscheduler.googleapis.com", "jobs", "keep-alive"),
                asset("run.googleapis.com/Service", "run.googleapis.com", "services", "pack-api")));
        assetPages.put("p2", page(null,
                asset("cloudscheduler.googleapis.com/Job", "cloudscheduler.googleapis.com", "jobs", "cleanup"),
                asset("secretmanager.googleapis.com/Secret", "secretmanager.googleapis.com", "secrets", "db")));
        service("pack-api", "CONDITION_SUCCEEDED", "");
        job("keep-alive", "ENABLED", null);
        job("cleanup", "ENABLED", 0);

        Inspection i = inspect();

        assertThat(i.products()).extracting(ProductReport::name)
                .containsExactly("Google Cloud Run", "Cloud Scheduler", "Cloud Storage", "Secret Manager");
        assertThat(product(i, "cloud-scheduler").resources()).containsExactly("keep-alive", "cleanup");
        // no check of its own: in the inventory, billing on, no incident = up
        assertThat(product(i, "cloud-storage").status()).isEqualTo(ProductStatus.UP);
        assertThat(product(i, "cloud-run").status()).isEqualTo(ProductStatus.UP);
        assertThat(product(i, "cloud-run").detail()).isEqualTo(Detail.of("detail.run-revision", "pack-api-00042-abc"));
        assertThat(product(i, "cloud-scheduler").status()).isEqualTo(ProductStatus.UP);
    }

    @Test
    void aCloudRunServiceThatIsNotReadyIsDown() {
        service("pack-api", "CONDITION_FAILED", "Revision failed to start");

        ProductReport run = product(inspect(), "cloud-run");

        assertThat(run.status()).isEqualTo(ProductStatus.DOWN);
        assertThat(run.detail()).isEqualTo(Detail.of("detail.run-not-ready", "pack-api", "Revision failed to start"));
    }

    @Test
    void aFailedNewRevisionWithTheOldOneServingIsAWarning() {
        serviceWithNewRevision("pack-api", "pack-api-00043-xyz", false);

        ProductReport run = product(inspect(), "cloud-run");

        assertThat(run.status()).isEqualTo(ProductStatus.WARNING);
        assertThat(run.detail()).isEqualTo(Detail.of("detail.run-revision-failed", "pack-api", "pack-api-00043-xyz"));
    }

    @Test
    void aDeployInProgressIsUp() {
        serviceWithNewRevision("pack-api", "pack-api-00043-xyz", true);

        assertThat(product(inspect(), "cloud-run").status()).isEqualTo(ProductStatus.UP);
    }

    @Test
    void aSchedulerJobWhoseLastRunFailedIsDownAndAPausedOneIsSaid() {
        assetPages.put("", page(null,
                asset("cloudscheduler.googleapis.com/Job", "cloudscheduler.googleapis.com", "jobs", "keep-alive"),
                asset("cloudscheduler.googleapis.com/Job", "cloudscheduler.googleapis.com", "jobs", "cleanup")));
        job("keep-alive", "ENABLED", 13);
        job("cleanup", "PAUSED", null);

        ProductReport scheduler = product(inspect(), "cloud-scheduler");

        assertThat(scheduler.status()).isEqualTo(ProductStatus.DOWN);
        assertThat(scheduler.detail()).isEqualTo(Detail.of("detail.job-failed", "keep-alive", "13"));

        job("keep-alive", "ENABLED", null);
        ProductReport paused = product(inspect(), "cloud-scheduler");
        assertThat(paused.status()).isEqualTo(ProductStatus.UP);
        assertThat(paused.detail()).isEqualTo(Detail.of("detail.job-paused", "cleanup"));
    }

    @Test
    void aFunctionShowsOnceInCloudFunctionsWithTheStatusOfTheServiceItRunsOn() {
        assetPages.put("", page(null,
                asset("run.googleapis.com/Service", "run.googleapis.com", "services", "pack-api"),
                asset("run.googleapis.com/Service", "run.googleapis.com", "services", "budget-guard"),
                asset("cloudfunctions.googleapis.com/Function", "cloudfunctions.googleapis.com", "functions", "budget-guard")));
        service("pack-api", "CONDITION_SUCCEEDED", "");
        service("budget-guard", "CONDITION_FAILED", "Container failed to start");

        Inspection i = inspect();

        assertThat(product(i, "cloud-run").resources()).containsExactly("pack-api");
        assertThat(product(i, "cloud-run").status()).isEqualTo(ProductStatus.UP);
        ProductReport functions = product(i, "cloud-functions");
        assertThat(functions.resources()).containsExactly("budget-guard");
        assertThat(functions.status()).isEqualTo(ProductStatus.DOWN);
        assertThat(functions.detail()).isEqualTo(Detail.of("detail.run-not-ready", "budget-guard", "Container failed to start"));

        service("budget-guard", "CONDITION_SUCCEEDED", "");
        assertThat(product(inspect(), "cloud-functions").status()).isEqualTo(ProductStatus.UP);
    }

    @Test
    void cloudRunWithOnlyFunctionsIsNotShownAndAFunctionWithoutAServiceIsUpByLayers1And2() {
        assetPages.put("", page(null,
                asset("run.googleapis.com/Service", "run.googleapis.com", "services", "budget-guard"),
                asset("cloudfunctions.googleapis.com/Function", "cloudfunctions.googleapis.com", "functions", "budget-guard"),
                asset("cloudfunctions.googleapis.com/CloudFunction", "cloudfunctions.googleapis.com", "functions", "old-one")));
        service("budget-guard", "CONDITION_SUCCEEDED", "");

        Inspection i = inspect();

        assertThat(i.products()).extracting(ProductReport::product).containsExactly("cloud-functions");
        assertThat(product(i, "cloud-functions").resources()).containsExactlyInAnyOrder("budget-guard", "old-one");
        assertThat(product(i, "cloud-functions").status()).isEqualTo(ProductStatus.UP);

        assetPages.put("", page(null,
                asset("cloudfunctions.googleapis.com/CloudFunction", "cloudfunctions.googleapis.com", "functions", "old-one")));
        assertThat(product(inspect(), "cloud-functions").status()).isEqualTo(ProductStatus.UP);
    }

    @Test
    void aRefusedCallMakesTheReadFail() {
        service("pack-api", "CONDITION_SUCCEEDED", "");
        forbiddenStatus = 403;

        assertThatThrownBy(this::inspect).hasMessageContaining("403").hasMessageContaining("Permission denied");
    }

    @Test
    void theTokenIsReusedWhileItLasts() {
        service("pack-api", "CONDITION_SUCCEEDED", "");

        inspect();
        inspect();

        assertThat(tokenCalls.get()).isEqualTo(1);
    }

    @Test
    void theKeyNeverShowsInAnError() {
        forbiddenStatus = 403;
        String key = key();

        assertThatThrownBy(() -> provider.inspect(new ProviderConnection(UUID.randomUUID(), UUID.randomUUID(),
                "google-cloud", key))).satisfies(e -> assertThat(e.getMessage()).doesNotContain("PRIVATE KEY"));
        assertThat(Set.of(provider.toString())).allSatisfy(s -> assertThat(s).doesNotContain("PRIVATE"));
    }

    // ------------------------------------------------------------------ app or background

    @Test
    void googlesOwnBucketsAndRepositoriesAreBackground() {
        assetPages.put("", page(null,
                asset("storage.googleapis.com/Bucket", "storage.googleapis.com", "buckets", "pack-prod_cloudbuild"),
                asset("storage.googleapis.com/Bucket", "storage.googleapis.com", "buckets", "run-sources-pack-prod-us-central1"),
                asset("artifactregistry.googleapis.com/Repository", "artifactregistry.googleapis.com", "repositories",
                        "cloud-run-source-deploy")));

        Inspection i = inspect();

        assertThat(product(i, "cloud-storage").background()).isTrue();
        assertThat(product(i, "artifact-registry").background()).isTrue();
    }

    @Test
    void aResourceGoogleLabelsAsManagedIsBackground() {
        assetPages.put("", page(null, asset("storage.googleapis.com/Bucket", "storage.googleapis.com", "buckets", "x-1",
                "{\"goog-managed-by\":\"cloudfunctions\"}")));

        assertThat(product(inspect(), "cloud-storage").background()).isTrue();
    }

    @Test
    void oneResourceOfTheAppMakesTheProductTheApps() {
        assetPages.put("", page(null,
                asset("storage.googleapis.com/Bucket", "storage.googleapis.com", "buckets", "pack-fotos"),
                asset("storage.googleapis.com/Bucket", "storage.googleapis.com", "buckets", "pack-prod_cloudbuild")));

        assertThat(product(inspect(), "cloud-storage").background()).isFalse();
    }

    @Test
    void anOutageOnABackgroundProductIsOnlyAWarning() {
        assetPages.put("", page(null,
                asset("storage.googleapis.com/Bucket", "storage.googleapis.com", "buckets", "pack-prod_cloudbuild")));
        incidents = "[" + incident("Google Cloud Storage", "SERVICE_OUTAGE", null, "us-central1") + "]";

        ProductReport storage = product(inspect(), "cloud-storage");

        assertThat(storage.status()).isEqualTo(ProductStatus.WARNING);
        assertThat(storage.detail().code()).isEqualTo("detail.provider-incident");
    }

    // ------------------------------------------------------------------ every product of the project

    @Test
    void theInventoryAsksForEveryResourceTypeNotOnlyTheCatalogs() {
        assetPages.put("", page(null));
        inspect();

        assertThat(searchedTypes).isEmpty();
    }

    @Test
    void productsTheCatalogKnowsAreRecognizedAppOrBackground() {
        assetPages.put("", page(null,
                asset("redis.googleapis.com/Instance", "redis.googleapis.com", "instances", "cache"),
                asset("logging.googleapis.com/LogBucket", "logging.googleapis.com", "buckets", "_Default"),
                asset("logging.googleapis.com/LogBucket", "logging.googleapis.com", "buckets", "_Required"),
                asset("iam.googleapis.com/ServiceAccount", "iam.googleapis.com", "serviceAccounts",
                        "872578691493-compute@developer.gserviceaccount.com")));

        Inspection i = inspect();

        assertThat(product(i, "memorystore-redis").name()).isEqualTo("Memorystore for Redis");
        assertThat(product(i, "memorystore-redis").background()).isFalse();
        // only what Google created by itself
        assertThat(product(i, "cloud-logging").background()).isTrue();
        assertThat(product(i, "iam").background()).isTrue();
    }

    @Test
    void aProductIsBackgroundOnlyWhenAllItsResourcesAreGooglesOwnNeverByItsType() {
        // the default network and its default rules: Google's; a network the person made: the app's
        assetPages.put("", page(null,
                asset("compute.googleapis.com/Network", "compute.googleapis.com", "networks", "default"),
                asset("compute.googleapis.com/Firewall", "compute.googleapis.com", "firewalls", "default-allow-ssh"),
                asset("iam.googleapis.com/ServiceAccount", "iam.googleapis.com", "serviceAccounts",
                        "ward-reader@pack-prod.iam.gserviceaccount.com"),
                asset("logging.googleapis.com/LogSink", "logging.googleapis.com", "sinks", "to-bigquery")));

        Inspection i = inspect();
        assertThat(product(i, "vpc-network").background()).isTrue();
        assertThat(product(i, "iam").background()).isFalse();
        assertThat(product(i, "cloud-logging").background()).isFalse();

        assetPages.put("", page(null,
                asset("compute.googleapis.com/Network", "compute.googleapis.com", "networks", "default"),
                asset("compute.googleapis.com/Network", "compute.googleapis.com", "networks", "pack-vpc")));
        assertThat(product(inspect(), "vpc-network").background()).isFalse();
    }

    @Test
    void aTypeTheCatalogDoesNotKnowStillShowsAppUnlessGoogleMadeIt() {
        assetPages.put("", page(null, asset("speech.googleapis.com/Config", "speech.googleapis.com", "configs", "cfg")));

        ProductReport other = product(inspect(), "speech/Config");

        assertThat(other.name()).isEqualTo("Config (speech)");
        assertThat(other.resources()).containsExactly("cfg");
        assertThat(other.status()).isEqualTo(ProductStatus.UP);
        assertThat(other.background()).isFalse();

        assetPages.put("", page(null, asset("speech.googleapis.com/Config", "speech.googleapis.com", "configs", "cfg",
                "{\"goog-managed-by\":\"vertex-ai\"}")));
        assertThat(product(inspect(), "speech/Config").background()).isTrue();
    }

    @Test
    void partsOfOtherProductsAreNotProductsOfTheirOwn() {
        assetPages.put("", page(null,
                asset("run.googleapis.com/Revision", "run.googleapis.com", "revisions", "pack-api-00042-abc"),
                asset("cloudresourcemanager.googleapis.com/Project", "cloudresourcemanager.googleapis.com", "projects", PROJECT),
                asset("serviceusage.googleapis.com/Service", "serviceusage.googleapis.com", "services", "run.googleapis.com")));

        assertThat(inspect().products()).isEmpty();
    }

    // ------------------------------------------------------------------ layer 1: the status page

    @Test
    void anOpenIncidentOnTheProductInItsRegionMakesItDownWithoutReadingLayer2() {
        // no service answer: reading layer 2 would fail
        incidents = "[" + incident("Cloud Run", "SERVICE_OUTAGE", null, "us-central1") + "]";

        ProductReport run = product(inspect(), "cloud-run");

        assertThat(run.status()).isEqualTo(ProductStatus.DOWN);
        assertThat(run.detail()).isEqualTo(Detail.of("detail.provider-incident", "Cloud Run is failing"));
    }

    @Test
    void aGlobalIncidentCounts() {
        incidents = "[" + incident("Cloud Run", "SERVICE_DISRUPTION", null, "global") + "]";

        assertThat(product(inspect(), "cloud-run").status()).isEqualTo(ProductStatus.DOWN);
    }

    @Test
    void anIncidentElsewhereClosedOrOnAnotherProductDoesNotCount() {
        service("pack-api", "CONDITION_SUCCEEDED", "");
        incidents = "[" + String.join(",",
                incident("Cloud Run", "SERVICE_OUTAGE", null, "europe-west2"),
                incident("Cloud Run", "SERVICE_OUTAGE", "2026-11-25T11:00:00+00:00", "us-central1"),
                incident("Google Cloud Storage", "SERVICE_OUTAGE", null, "us-central1")) + "]";

        assertThat(product(inspect(), "cloud-run").status()).isEqualTo(ProductStatus.UP);
    }

    @Test
    void anInformationIncidentIsAWarningAndLayer2IsStillRead() {
        service("pack-api", "CONDITION_SUCCEEDED", "");
        incidents = "[" + incident("Cloud Run", "SERVICE_INFORMATION", null, "us-central1") + "]";

        ProductReport run = product(inspect(), "cloud-run");

        assertThat(run.status()).isEqualTo(ProductStatus.WARNING);
        assertThat(run.detail()).isEqualTo(Detail.of("detail.provider-notice", "Cloud Run is failing"));
    }

    @Test
    void anOutageWinsOverANotice() {
        incidents = "[" + String.join(",",
                incident("Cloud Run", "SERVICE_INFORMATION", null, "us-central1"),
                incident("Cloud Run", "SERVICE_OUTAGE", null, "us-central1")) + "]";

        ProductReport run = product(inspect(), "cloud-run");

        assertThat(run.status()).isEqualTo(ProductStatus.DOWN);
        assertThat(run.detail().code()).isEqualTo("detail.provider-incident");
    }

    @Test
    void aNoticeDoesNotHideALayer2Red() {
        service("pack-api", "CONDITION_SUCCEEDED", "");
        billingEnabled = false;
        incidents = "[" + incident("Cloud Run", "SERVICE_INFORMATION", null, "us-central1") + "]";

        ProductReport run = product(inspect(), "cloud-run");

        assertThat(run.status()).isEqualTo(ProductStatus.DOWN);
        assertThat(run.detail()).isEqualTo(Detail.of("detail.billing-off"));
    }

    @Test
    void aSharedProductWithAnIncidentIsDown() {
        assetPages.put("", page(null,
                asset("artifactregistry.googleapis.com/Repository", "artifactregistry.googleapis.com", "repositories", "images")));
        incidents = "[" + incident("Artifact Registry", "SERVICE_DISRUPTION", null, "us-central1") + "]";

        assertThat(product(inspect(), "artifact-registry").status()).isEqualTo(ProductStatus.DOWN);
    }

    @Test
    void aMultiRegionResourceCountsAnIncidentInAnyRegion() {
        assetPages.put("", page(null, "{\"name\":\"//storage.googleapis.com/projects/_/buckets/fotos\","
                + "\"assetType\":\"storage.googleapis.com/Bucket\",\"location\":\"US\"}"));
        incidents = "[" + incident("Google Cloud Storage", "SERVICE_OUTAGE", null, "us-east4") + "]";

        assertThat(product(inspect(), "cloud-storage").status()).isEqualTo(ProductStatus.DOWN);
    }

    @Test
    void aStatusPageThatDoesNotAnswerSkipsLayer1() {
        service("pack-api", "CONDITION_SUCCEEDED", "");
        statusPageCode = 500;

        assertThat(product(inspect(), "cloud-run").status()).isEqualTo(ProductStatus.UP);
    }

    @Test
    void theStatusPageIsReadOnceForChecksCloseTogether() {
        service("pack-api", "CONDITION_SUCCEEDED", "");

        inspect();
        inspect();

        assertThat(statusPageCalls.get()).isEqualTo(1);
    }

    // ------------------------------------------------------------------ layer 2: billing

    @Test
    void billingOffMakesEveryProductDown() {
        assetPages.put("", page(null,
                asset("run.googleapis.com/Service", "run.googleapis.com", "services", "pack-api"),
                asset("secretmanager.googleapis.com/Secret", "secretmanager.googleapis.com", "secrets", "db")));
        service("pack-api", "CONDITION_SUCCEEDED", "");
        billingEnabled = false;

        Inspection i = inspect();

        assertThat(i.products()).hasSize(2).allSatisfy(p -> {
            assertThat(p.status()).isEqualTo(ProductStatus.DOWN);
            assertThat(p.detail()).isEqualTo(Detail.of("detail.billing-off"));
        });
    }

    @Test
    void anIncidentComesBeforeBilling() {
        billingEnabled = false;
        incidents = "[" + incident("Cloud Run", "SERVICE_OUTAGE", null, "us-central1") + "]";

        assertThat(product(inspect(), "cloud-run").detail().code()).isEqualTo("detail.provider-incident");
    }

    @Test
    void theCloudBillingApiMustBeOn() {
        billingApiOff = true;

        assertThat(codes(provider.validate(key()))).containsExactly("key.billing-api-off");
    }

    @Test
    void readingBillingNeedsTheBrowserRole() {
        granted = READ_ONLY.stream().filter(p -> !p.equals("resourcemanager.projects.get")).toList();

        Validation v = provider.validate(key());

        assertThat(v.problems()).containsExactly(Detail.of("key.missing", "resourcemanager.projects.get", "Browser"));
    }
}
