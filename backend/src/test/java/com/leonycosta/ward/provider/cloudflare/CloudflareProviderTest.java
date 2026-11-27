package com.leonycosta.ward.provider.cloudflare;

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

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

// Cloudflare against a fake Cloudflare API (MockWebServer): the token is checked — active, one account, and only Read
// permissions, which Ward sees by reading the token's own details — then the project's products are read.
class CloudflareProviderTest {

    private static final String TOKEN = "cf-secret-token-123";
    private static final String ACCOUNT = "acc-1";
    private static final String TOKEN_ID = "tok-1";

    private MockWebServer cloudflare;
    CloudflareProvider provider;

    // the fake API's state, changed by each test
    volatile String accounts = "[{\"id\":\"" + ACCOUNT + "\",\"name\":\"Pack\"}]";
    volatile boolean accountToken = true;           // false = a user token
    volatile String tokenStatus = "active";
    volatile int detailsCode = 200;
    volatile List<String> permissions = new ArrayList<>(CloudflareProducts.REQUIRED);
    final List<String> authorizations = new CopyOnWriteArrayList<>();
    // the rest of the API, by path: an answer ("result" of the envelope), or an error status
    final Map<String, String> api = new ConcurrentHashMap<>();
    final Map<String, Integer> errors = new ConcurrentHashMap<>();
    volatile long requestsToday = 1_000;
    volatile String statusComponents = "[]";
    final AtomicInteger layer2Calls = new AtomicInteger();

    // "now" for the tests: 2026-11-26 15:00 UTC
    static final Instant NOW = Instant.parse("2026-11-26T15:00:00Z");

    @BeforeEach
    void start() throws Exception {
        cloudflare = new MockWebServer();
        cloudflare.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                return answer(request);
            }
        });
        cloudflare.start();
        String base = cloudflare.url("").toString().replaceAll("/$", "");
        provider = new CloudflareProvider(new CloudflareEndpoints(base, base), RestClient.builder(),
                Clock.fixed(NOW, ZoneOffset.UTC));
        // the Pack's account: one Worker, deployed, reached at its workers.dev address only
        api.put("/accounts/" + ACCOUNT + "/workers/scripts", "[{\"id\":\"pack-loja\"}]");
        api.put("/accounts/" + ACCOUNT + "/workers/scripts/pack-loja/deployments",
                "{\"deployments\":[{\"id\":\"d1\",\"created_on\":\"2026-11-20T10:00:00Z\"}]}");
        api.put("/accounts/" + ACCOUNT + "/workers/domains", "[]");
        api.put("/zones", "[]");
        api.put("/accounts/" + ACCOUNT + "/pages/projects", "[]");
        api.put("/accounts/" + ACCOUNT + "/r2/buckets", "{\"buckets\":[]}");
        api.put("/accounts/" + ACCOUNT + "/d1/database", "[]");
        api.put("/accounts/" + ACCOUNT + "/storage/kv/namespaces", "[]");
        errors.put("/accounts/" + ACCOUNT + "/subscriptions", 403);
    }

    @AfterEach
    void stop() {
        cloudflare.close();
    }

    // ------------------------------------------------------------------ the fake Cloudflare

    MockResponse answer(RecordedRequest request) {
        String path = request.getUrl().encodedPath();
        if (path.equals("/api/v2/summary.json")) {
            return new MockResponse.Builder().addHeader("Content-Type", "application/json")
                    .body("{\"components\":" + statusComponents + ",\"incidents\":[]}").build();
        }
        authorizations.add(String.valueOf(request.getHeaders().get("Authorization")));
        if (!("Bearer " + TOKEN).equals(request.getHeaders().get("Authorization"))) {
            return invalid();
        }
        return switch (path) {
            case "/accounts" -> ok(accounts);
            case "/accounts/" + ACCOUNT + "/tokens/verify" -> accountToken ? verified() : invalid();
            case "/user/tokens/verify" -> accountToken ? invalid() : verified();
            case "/accounts/" + ACCOUNT + "/tokens/" + TOKEN_ID -> accountToken ? details() : invalid();
            case "/user/tokens/" + TOKEN_ID -> accountToken ? invalid() : details();
            default -> other(path, request);
        };
    }

    // the inventory and layer 2
    MockResponse other(String path, RecordedRequest request) {
        // the inventory lists are the catalog's; anything else is a layer 2 read
        boolean inventory = CloudflareProducts.ALL.stream().anyMatch(p -> path.equals("/accounts/" + ACCOUNT + p.list()));
        if (!inventory) {
            layer2Calls.incrementAndGet();
        }
        if (path.equals("/graphql")) {
            return new MockResponse.Builder().addHeader("Content-Type", "application/json")
                    .body("{\"data\":{\"viewer\":{\"accounts\":[{\"workersInvocationsAdaptive\":[{\"sum\":{\"requests\":"
                            + requestsToday + "}}]}]}},\"errors\":null}").build();
        }
        if (errors.containsKey(path)) {
            return new MockResponse.Builder().code(errors.get(path)).addHeader("Content-Type", "application/json")
                    .body("{\"success\":false,\"errors\":[{\"code\":10000,\"message\":\"Authentication error\"}]}").build();
        }
        if (api.containsKey(path)) {
            return ok(api.get(path));
        }
        return new MockResponse.Builder().code(404).body("{\"success\":false}").build();
    }

    static MockResponse ok(String result) {
        return new MockResponse.Builder().addHeader("Content-Type", "application/json")
                .body("{\"success\":true,\"errors\":[],\"result\":" + result + "}").build();
    }

    static MockResponse invalid() {
        return new MockResponse.Builder().code(401).addHeader("Content-Type", "application/json")
                .body("{\"success\":false,\"errors\":[{\"code\":1000,\"message\":\"Invalid API Token\"}]}").build();
    }

    private MockResponse verified() {
        return ok("{\"id\":\"" + TOKEN_ID + "\",\"status\":\"" + tokenStatus + "\"}");
    }

    private MockResponse details() {
        if (detailsCode != 200) {
            return new MockResponse.Builder().code(detailsCode).addHeader("Content-Type", "application/json")
                    .body("{\"success\":false,\"errors\":[{\"code\":9109,\"message\":\"Unauthorized to access requested resource\"}]}").build();
        }
        StringBuilder groups = new StringBuilder();
        for (String p : permissions) {
            groups.append(groups.isEmpty() ? "" : ",").append("{\"id\":\"").append(p.hashCode()).append("\",\"name\":\"").append(p).append("\"}");
        }
        return ok("{\"id\":\"" + TOKEN_ID + "\",\"name\":\"ward-reader\",\"status\":\"" + tokenStatus + "\","
                + "\"policies\":[{\"id\":\"pol\",\"effect\":\"allow\",\"permission_groups\":[" + groups + "],"
                + "\"resources\":{\"com.cloudflare.api.account." + ACCOUNT + "\":\"*\"}}]}");
    }

    private static List<String> codes(Validation v) {
        return v.problems().stream().map(Detail::code).toList();
    }

    // ------------------------------------------------------------------ the token

    @Test
    void aReadOnlyTokenForOneAccountIsValidWithItsAccount() {
        Validation v = provider.validate(TOKEN);

        assertThat(v.valid()).isTrue();
        assertThat(v.account()).isEqualTo("Pack · ward-reader");
    }

    @Test
    void aUserTokenIsCheckedTheSameWay() {
        accountToken = false;

        assertThat(provider.validate(TOKEN).valid()).isTrue();
    }

    @Test
    void anInvalidOrInactiveTokenIsRefused() {
        assertThat(codes(provider.validate("wrong-token"))).containsExactly("key.cloudflare-inactive");

        tokenStatus = "disabled";
        assertThat(codes(provider.validate(TOKEN))).containsExactly("key.cloudflare-inactive");
    }

    @Test
    void somethingThatIsNotATokenIsRefusedWithoutBeingSent() {
        // e.g. Cloudflare's whole "test this token" curl command pasted instead of the token
        String pasted = "curl -X GET \"https://api.cloudflare.com/client/v4/user/tokens/verify\" \\\n"
                + "     -H \"Authorization: Bearer " + TOKEN + "\"";

        Validation v = provider.validate(pasted);

        assertThat(codes(v)).containsExactly("key.cloudflare-not-a-token");
        assertThat(authorizations).isEmpty();
        assertThat(v.toString()).doesNotContain(TOKEN);
    }

    @Test
    void aTokenThatReachesTwoAccountsOrNoneIsRefused() {
        accounts = "[{\"id\":\"" + ACCOUNT + "\",\"name\":\"Pack\"},{\"id\":\"acc-2\",\"name\":\"Other\"}]";
        assertThat(codes(provider.validate(TOKEN))).containsExactly("key.cloudflare-one-account");

        accounts = "[]";
        assertThat(codes(provider.validate(TOKEN))).containsExactly("key.cloudflare-one-account");
    }

    @Test
    void aPermissionThatIsNotReadIsRefusedByName() {
        permissions.add("Workers Scripts Write");

        Validation v = provider.validate(TOKEN);

        assertThat(v.valid()).isFalse();
        assertThat(v.problems()).contains(Detail.of("key.cloudflare-can-write", "Workers Scripts Write"));
    }

    @Test
    void aMissingPermissionIsNamed() {
        permissions.remove("D1 Read");

        assertThat(provider.validate(TOKEN).problems()).containsExactly(Detail.of("key.cloudflare-missing", "D1 Read"));
    }

    @Test
    void permissionsThatCannotBeReadAreRefused() {
        detailsCode = 403;

        assertThat(codes(provider.validate(TOKEN))).containsExactly("key.cloudflare-cannot-confirm");
    }

    @Test
    void theTokenGoesOnlyInTheAuthorizationHeaderAndNeverInAProblem() {
        permissions.add("Workers Scripts Write");

        Validation v = provider.validate(TOKEN);

        assertThat(authorizations).allMatch(a -> a.equals("Bearer " + TOKEN));
        assertThat(v.toString()).doesNotContain(TOKEN);
    }

    // ------------------------------------------------------------------ resources to choose

    @Test
    void itChoosesResourcesAndTheCheckListsTheAccountsResourcesByProduct() {
        api.put("/accounts/" + ACCOUNT + "/workers/scripts", "[{\"id\":\"pack-loja\"},{\"id\":\"blog\"}]");
        api.put("/accounts/" + ACCOUNT + "/r2/buckets", "{\"buckets\":[{\"name\":\"fotos\"}]}");

        assertThat(provider.choosesResources()).isTrue();
        assertThat(provider.validate(TOKEN).resources())
                .isEqualTo(Map.of("workers", List.of("pack-loja", "blog"), "r2", List.of("fotos")));
        assertThat(provider.resources(TOKEN)).containsEntry("workers", List.of("pack-loja", "blog"));
        assertThat(provider.resources("wrong-token")).isEmpty();
    }

    @Test
    void theNewerProductsAreListedWhenTheTokenCanReadThem() {
        api.put("/accounts/" + ACCOUNT + "/queues", "[{\"queue_name\":\"jobs\"}]");
        api.put("/accounts/" + ACCOUNT + "/workers/durable_objects/namespaces", "[{\"name\":\"Room\"}]");
        api.put("/accounts/" + ACCOUNT + "/hyperdrive/configs", "[{\"name\":\"pack-db\"}]");
        api.put("/accounts/" + ACCOUNT + "/vectorize/v2/indexes", "[{\"name\":\"search\"}]");
        api.put("/accounts/" + ACCOUNT + "/workflows", "[{\"name\":\"checkout\"}]");

        assertThat(provider.validate(TOKEN).resources()).containsEntry("queues", List.of("jobs"))
                .containsEntry("durable-objects", List.of("Room")).containsEntry("hyperdrive", List.of("pack-db"))
                .containsEntry("vectorize", List.of("search")).containsEntry("workflows", List.of("checkout"));
    }

    @Test
    void aProductTheTokenCannotReadIsLeftOutAndTheTokenIsStillAccepted() {
        // "Queues Read" is optional: without it, Cloudflare answers 403 and Queues just does not show
        errors.put("/accounts/" + ACCOUNT + "/queues", 403);
        api.put("/accounts/" + ACCOUNT + "/workers/scripts", "[{\"id\":\"pack-loja\"}]");

        var v = provider.validate(TOKEN);

        assertThat(v.valid()).isTrue();
        assertThat(v.resources()).containsOnlyKeys("workers");
    }

    // ------------------------------------------------------------------ inventory

    Inspection inspect(Map<String, List<String>> chosen) {
        return provider.inspect(new ProviderConnection(UUID.randomUUID(), UUID.randomUUID(), "cloudflare", TOKEN, chosen));
    }

    static ProductReport product(Inspection i, String key) {
        return i.products().stream().filter(p -> p.product().equals(key)).findFirst().orElseThrow();
    }

    @Test
    void onlyTheTickedResourcesAreChecked() {
        api.put("/accounts/" + ACCOUNT + "/workers/scripts", "[{\"id\":\"pack-loja\"},{\"id\":\"blog\"}]");
        api.put("/accounts/" + ACCOUNT + "/r2/buckets", "{\"buckets\":[{\"name\":\"fotos\"}]}");

        Inspection i = inspect(Map.of("workers", List.of("pack-loja")));

        assertThat(i.products()).extracting(ProductReport::product).containsExactly("workers");
        assertThat(product(i, "workers").resources()).containsExactly("pack-loja");
        assertThat(product(i, "workers").name()).isEqualTo("Cloudflare Workers");
        assertThat(product(i, "workers").status()).isEqualTo(ProductStatus.UP);
    }

    @Test
    void aTickedResourceThatNoLongerExistsIsDown() {
        Inspection i = inspect(Map.of("workers", List.of("pack-loja", "old-site")));

        assertThat(product(i, "workers").status()).isEqualTo(ProductStatus.DOWN);
        assertThat(product(i, "workers").detail()).isEqualTo(Detail.of("detail.cloudflare-gone", "old-site"));
    }

    @Test
    void aTokenNoLongerAcceptedMakesTheReadFail() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> provider.inspect(new ProviderConnection(
                UUID.randomUUID(), UUID.randomUUID(), "cloudflare", "wrong-token", Map.of("workers", List.of("pack-loja")))))
                .isInstanceOf(RuntimeException.class)
                .hasMessageNotContaining("wrong-token");
    }

    // ------------------------------------------------------------------ layer 1

    @Test
    void anOutageOnTheStatusPageIsDownWithoutReadingLayer2() {
        statusComponents = "[{\"id\":\"w\",\"name\":\"Workers\",\"status\":\"major_outage\"}]";

        ProductReport workers = product(inspect(Map.of("workers", List.of("pack-loja"))), "workers");

        assertThat(workers.status()).isEqualTo(ProductStatus.DOWN);
        assertThat(workers.detail()).isEqualTo(Detail.of("detail.provider-incident", "Workers: major outage"));
        assertThat(layer2Calls.get()).isZero();
    }

    @Test
    void aDegradedProductIsAWarningUnlessLayer2FindsWorse() {
        statusComponents = "[{\"id\":\"w\",\"name\":\"Workers\",\"status\":\"degraded_performance\"}]";

        ProductReport workers = product(inspect(Map.of("workers", List.of("pack-loja"))), "workers");
        assertThat(workers.status()).isEqualTo(ProductStatus.WARNING);
        assertThat(workers.detail()).isEqualTo(Detail.of("detail.provider-notice", "Workers: degraded performance"));

        api.put("/accounts/" + ACCOUNT + "/workers/scripts/pack-loja/deployments", "{\"deployments\":[]}");
        assertThat(product(inspect(Map.of("workers", List.of("pack-loja"))), "workers").status())
                .isEqualTo(ProductStatus.DOWN);
    }

    // ------------------------------------------------------------------ layer 2: Workers

    private void customDomain(String zoneStatus, String certStatus, String expiresOn) {
        api.put("/accounts/" + ACCOUNT + "/workers/domains",
                "[{\"hostname\":\"pack.com.br\",\"service\":\"pack-loja\",\"zone_id\":\"z1\",\"zone_name\":\"pack.com.br\"}]");
        api.put("/zones/z1", "{\"id\":\"z1\",\"name\":\"pack.com.br\",\"status\":\"" + zoneStatus + "\"}");
        api.put("/zones/z1/ssl/certificate_packs", "[{\"hosts\":[\"pack.com.br\"],\"status\":\"" + certStatus + "\","
                + "\"certificates\":[{\"expires_on\":\"" + expiresOn + "\"}]}]");
    }

    private ProductReport workers() {
        return product(inspect(Map.of("workers", List.of("pack-loja"))), "workers");
    }

    @Test
    void aWorkerWithoutADeploymentIsDown() {
        api.put("/accounts/" + ACCOUNT + "/workers/scripts/pack-loja/deployments", "{\"deployments\":[]}");

        assertThat(workers().status()).isEqualTo(ProductStatus.DOWN);
        assertThat(workers().detail()).isEqualTo(Detail.of("detail.cloudflare-no-deployment", "pack-loja"));
    }

    @Test
    void aCustomDomainWhoseZoneIsNotActiveIsDown() {
        customDomain("pending", "active", "2027-02-01T00:00:00Z");

        assertThat(workers().status()).isEqualTo(ProductStatus.DOWN);
        assertThat(workers().detail()).isEqualTo(Detail.of("detail.cloudflare-domain-inactive", "pack.com.br"));
    }

    @Test
    void aCertificateNotActiveIsDownAndOneExpiringSoonIsAWarning() {
        customDomain("active", "expired", "2026-11-20T00:00:00Z");
        assertThat(workers().status()).isEqualTo(ProductStatus.DOWN);
        assertThat(workers().detail()).isEqualTo(Detail.of("detail.cloudflare-certificate", "pack.com.br"));

        customDomain("active", "active", "2026-12-06T15:00:00Z");
        assertThat(workers().status()).isEqualTo(ProductStatus.WARNING);
        assertThat(workers().detail()).isEqualTo(Detail.of("detail.cloudflare-certificate-expiring", "pack.com.br", "10"));

        customDomain("active", "active", "2027-02-01T00:00:00Z");
        assertThat(workers().status()).isEqualTo(ProductStatus.UP);
    }

    @Test
    void aRouteOnAZoneThatIsNotActiveIsDown() {
        api.put("/zones", "[{\"id\":\"z2\",\"name\":\"pack.dev\",\"status\":\"moved\"}]");
        api.put("/zones/z2/workers/routes", "[{\"pattern\":\"pack.dev/*\",\"script\":\"pack-loja\"}]");

        assertThat(workers().status()).isEqualTo(ProductStatus.DOWN);
        assertThat(workers().detail()).isEqualTo(Detail.of("detail.cloudflare-domain-inactive", "pack.dev"));
    }

    @Test
    void theFreePlansDailyLimitReachedIsDownAndCloseToItIsAWarning() {
        requestsToday = 100_000;
        assertThat(workers().status()).isEqualTo(ProductStatus.DOWN);
        assertThat(workers().detail()).isEqualTo(Detail.of("detail.cloudflare-limit-reached", "100000"));

        requestsToday = 85_000;
        assertThat(workers().status()).isEqualTo(ProductStatus.WARNING);
        assertThat(workers().detail()).isEqualTo(Detail.of("detail.cloudflare-limit-close", "85", "100000"));
    }

    @Test
    void aPaidPlanHasNoDailyLimit() {
        errors.remove("/accounts/" + ACCOUNT + "/subscriptions");
        api.put("/accounts/" + ACCOUNT + "/subscriptions", "[{\"rate_plan\":{\"id\":\"workers_paid\"}}]");
        requestsToday = 2_000_000;

        assertThat(workers().status()).isEqualTo(ProductStatus.UP);
    }

    @Test
    void errorsOfTheWorkersOwnCodeNeverCount() {
        // the API reports invocations, not their outcome: only the request count is read, so a Worker throwing
        // exceptions stays UP (Leony's rule: the app's own code is not checked)
        requestsToday = 5_000;

        assertThat(workers().status()).isEqualTo(ProductStatus.UP);
    }

    // ------------------------------------------------------------------ layer 2: the other products

    @Test
    void aPagesProjectWithoutAProductionDeploymentOrWithAnInactiveDomainIsDown() {
        api.put("/accounts/" + ACCOUNT + "/pages/projects", "[{\"name\":\"docs\",\"canonical_deployment\":null}]");
        api.put("/accounts/" + ACCOUNT + "/pages/projects/docs/domains", "[]");
        ProductReport pages = product(inspect(Map.of("pages", List.of("docs"))), "pages");
        assertThat(pages.status()).isEqualTo(ProductStatus.DOWN);
        assertThat(pages.detail()).isEqualTo(Detail.of("detail.cloudflare-no-deployment", "docs"));

        api.put("/accounts/" + ACCOUNT + "/pages/projects", "[{\"name\":\"docs\",\"canonical_deployment\":{\"id\":\"x\"}}]");
        api.put("/accounts/" + ACCOUNT + "/pages/projects/docs/domains", "[{\"name\":\"docs.pack.com.br\",\"status\":\"pending\"}]");
        pages = product(inspect(Map.of("pages", List.of("docs"))), "pages");
        assertThat(pages.status()).isEqualTo(ProductStatus.DOWN);
        assertThat(pages.detail()).isEqualTo(Detail.of("detail.cloudflare-domain-inactive", "docs.pack.com.br"));

        api.put("/accounts/" + ACCOUNT + "/pages/projects/docs/domains", "[{\"name\":\"docs.pack.com.br\",\"status\":\"active\"}]");
        assertThat(product(inspect(Map.of("pages", List.of("docs"))), "pages").status()).isEqualTo(ProductStatus.UP);
    }

    @Test
    void aD1DatabaseAtItsSizeLimitIsDownAndCloseToItIsAWarning() {
        // free plan: 500 MB per database
        api.put("/accounts/" + ACCOUNT + "/d1/database", "[{\"uuid\":\"u1\",\"name\":\"main\",\"file_size\":524288000}]");
        ProductReport d1 = product(inspect(Map.of("d1", List.of("main"))), "d1");
        assertThat(d1.status()).isEqualTo(ProductStatus.DOWN);
        assertThat(d1.detail()).isEqualTo(Detail.of("detail.cloudflare-database-full", "main"));

        api.put("/accounts/" + ACCOUNT + "/d1/database", "[{\"uuid\":\"u1\",\"name\":\"main\",\"file_size\":440401920}]");
        d1 = product(inspect(Map.of("d1", List.of("main"))), "d1");
        assertThat(d1.status()).isEqualTo(ProductStatus.WARNING);
        assertThat(d1.detail()).isEqualTo(Detail.of("detail.cloudflare-database-close", "main", "84"));
    }

    @Test
    void r2AndKvWithoutAStateOfTheirOwnAreUpWhileTheyExist() {
        api.put("/accounts/" + ACCOUNT + "/r2/buckets", "{\"buckets\":[{\"name\":\"fotos\"}]}");
        api.put("/accounts/" + ACCOUNT + "/storage/kv/namespaces", "[{\"id\":\"n1\",\"title\":\"sessions\"}]");

        Inspection i = inspect(Map.of("r2", List.of("fotos"), "kv", List.of("sessions")));

        assertThat(i.products()).extracting(ProductReport::product).containsExactly("r2", "kv");
        assertThat(i.products()).allSatisfy(p -> assertThat(p.status()).isEqualTo(ProductStatus.UP));
    }

    @Test
    void aCheckThatCannotBeReadIsSkipped() {
        customDomain("active", "active", "2027-02-01T00:00:00Z");
        errors.put("/zones/z1/ssl/certificate_packs", 403);

        assertThat(workers().status()).isEqualTo(ProductStatus.UP);
    }
}
