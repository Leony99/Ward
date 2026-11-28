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

import static org.assertj.core.api.Assertions.assertThat;

// Cloudflare against a fake Cloudflare API (MockWebServer): the token is checked — active, one account, and only Read
// permissions, which Ward sees by reading the token's own details — then the project's products are read the same way
// as Google's: layer 1 the status page, layer 2 the state of each ticked resource from the product's own list (a
// product with a state table) or exists = up (one without). Zones bring the features every zone has, and the ones a
// zone setting turns on.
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
    volatile String statusComponents = "[]";
    // every path Ward asked for
    final List<String> requested = new CopyOnWriteArrayList<>();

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
        // an account with one Worker and no zone
        api.put("/accounts/" + ACCOUNT + "/workers/scripts", "[{\"id\":\"pack-loja\"}]");
        api.put("/zones", "[]");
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

    // the product lists and the zone settings; anything not set is a 404
    MockResponse other(String path, RecordedRequest request) {
        requested.add(path);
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

    // an allow-list: a Read permission Ward does not use (some read people's data: logs, stored objects) is refused too
    @Test
    void aReadPermissionWardDoesNotUseIsRefusedByName() {
        permissions.add("Workers KV Storage Read");
        permissions.add("Account Settings Read");

        Validation v = provider.validate(TOKEN);

        assertThat(v.valid()).isFalse();
        assertThat(v.problems()).containsExactly(Detail.of("key.cloudflare-not-used", "Account Settings Read"));
    }

    @Test
    void everyPermissionTheCatalogNamesIsAccepted() {
        permissions.addAll(CloudflareProducts.ALLOWED);

        assertThat(provider.validate(TOKEN).problems()).isEmpty();
    }

    // an id Cloudflare answers goes into the next path only if it is an id
    @Test
    void anIdThatIsNotAnIdNeverReachesAPath() {
        assertThat(CloudflareProvider.id("0123abcd_-")).isEqualTo("0123abcd_-");
        for (String bad : new String[]{"a/b", "a?b", "a#b", "..", "", "a b"}) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> CloudflareProvider.id(bad)).as(bad)
                    .isInstanceOf(RuntimeException.class);
        }
    }

    @Test
    void aMissingPermissionIsNamed() {
        permissions.remove("Zone Read");

        assertThat(provider.validate(TOKEN).problems()).containsExactly(Detail.of("key.cloudflare-missing", "Zone Read"));
    }

    @Test
    void onlyZoneReadIsRequiredEveryProductsPermissionIsOptional() {
        permissions = new ArrayList<>(List.of("Zone Read"));

        assertThat(provider.validate(TOKEN).valid()).isTrue();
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

    @Test
    void zonesAndWhatTheyHoldAreListedToTickButNotTheFeaturesEveryZoneHas() {
        api.put("/zones", "[{\"id\":\"z1\",\"name\":\"pack.com\",\"status\":\"active\"}]");
        api.put("/zones/z1/healthchecks", "[{\"name\":\"api-check\",\"status\":\"healthy\"}]");

        Map<String, List<String>> resources = provider.validate(TOKEN).resources();

        assertThat(resources).containsEntry("zones", List.of("pack.com")).containsEntry("health-checks", List.of("api-check"));
        assertThat(resources).doesNotContainKeys("dns", "cdn-cache", "argo-smart-routing");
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
    void anOutageOnTheStatusPageIsDown() {
        statusComponents = "[{\"id\":\"w\",\"name\":\"Workers\",\"status\":\"major_outage\"}]";

        ProductReport workers = product(inspect(Map.of("workers", List.of("pack-loja"))), "workers");

        assertThat(workers.status()).isEqualTo(ProductStatus.DOWN);
        assertThat(workers.detail()).isEqualTo(Detail.of("detail.provider-incident", "Workers: major outage"));
    }

    @Test
    void aDegradedProductIsAWarningUnlessLayer2FindsWorse() {
        statusComponents = "[{\"id\":\"p\",\"name\":\"Pages\",\"status\":\"degraded_performance\"}]";
        pagesProject("success");

        ProductReport pages = product(inspect(Map.of("pages", List.of("pack-site"))), "pages");
        assertThat(pages.status()).isEqualTo(ProductStatus.WARNING);
        assertThat(pages.detail()).isEqualTo(Detail.of("detail.provider-notice", "Pages: degraded performance"));

        pagesProject("failure");
        assertThat(product(inspect(Map.of("pages", List.of("pack-site"))), "pages").status()).isEqualTo(ProductStatus.DOWN);
    }

    // ------------------------------------------------------------------ layer 2: the state, or exists = up

    private void pagesProject(String stage) {
        api.put("/accounts/" + ACCOUNT + "/pages/projects", "[{\"name\":\"pack-site\",\"latest_deployment\":"
                + "{\"latest_stage\":{\"name\":\"deploy\",\"status\":\"" + stage + "\"}}}]");
    }

    @Test
    void aProductWithAStateIsReadByItsTableFromItsOwnList() {
        pagesProject("success");
        assertThat(product(inspect(Map.of("pages", List.of("pack-site"))), "pages").status()).isEqualTo(ProductStatus.UP);

        pagesProject("failure");
        ProductReport failed = product(inspect(Map.of("pages", List.of("pack-site"))), "pages");
        assertThat(failed.status()).isEqualTo(ProductStatus.DOWN);
        assertThat(failed.detail()).isEqualTo(Detail.of("detail.resource-state", "pack-site", "failure"));
    }

    @Test
    void theWorstTickedResourceDecides() {
        api.put("/accounts/" + ACCOUNT + "/cfd_tunnel", "[{\"name\":\"office\",\"status\":\"healthy\"},"
                + "{\"name\":\"db\",\"status\":\"degraded\"},{\"name\":\"old\",\"status\":\"down\"}]");

        assertThat(product(inspect(Map.of("tunnel", List.of("office", "db"))), "tunnel").status()).isEqualTo(ProductStatus.WARNING);
        ProductReport down = product(inspect(Map.of("tunnel", List.of("office", "db", "old"))), "tunnel");
        assertThat(down.status()).isEqualTo(ProductStatus.DOWN);
        assertThat(down.detail()).isEqualTo(Detail.of("detail.resource-state", "old", "down"));
    }

    @Test
    void aStateTheTableDoesNotKnowFollowsTheWordRule() {
        api.put("/accounts/" + ACCOUNT + "/cfd_tunnel", "[{\"name\":\"office\",\"status\":\"brand_new_error\"}]");

        assertThat(product(inspect(Map.of("tunnel", List.of("office"))), "tunnel").status()).isEqualTo(ProductStatus.DOWN);
    }

    @Test
    void aProductWithoutAStateIsUpWhileItExistsAndNothingElseIsAsked() {
        api.put("/accounts/" + ACCOUNT + "/r2/buckets", "{\"buckets\":[{\"name\":\"fotos\"}]}");

        Inspection i = inspect(Map.of("workers", List.of("pack-loja"), "r2", List.of("fotos")));

        assertThat(i.products()).extracting(ProductReport::status).containsOnly(ProductStatus.UP);
        // no deployments, domains, certificates or daily requests: only the lists
        assertThat(requested).noneMatch(p -> p.contains("deployments") || p.contains("graphql") || p.contains("certificate"));
    }

    // ------------------------------------------------------------------ zones

    @Test
    void aTickedZoneIsReadByItsStateAndBringsTheFeaturesEveryZoneHas() {
        api.put("/zones", "[{\"id\":\"z1\",\"name\":\"pack.com\",\"status\":\"active\"}]");

        Inspection i = inspect(Map.of("zones", List.of("pack.com")));

        assertThat(product(i, "zones").status()).isEqualTo(ProductStatus.UP);
        assertThat(product(i, "dns").resources()).containsExactly("pack.com");
        assertThat(product(i, "cdn-cache").resources()).containsExactly("pack.com");

        api.put("/zones", "[{\"id\":\"z1\",\"name\":\"pack.com\",\"status\":\"pending\"}]");
        assertThat(product(inspect(Map.of("zones", List.of("pack.com"))), "zones").status()).isEqualTo(ProductStatus.WARNING);

        api.put("/zones", "[{\"id\":\"z1\",\"name\":\"pack.com\",\"status\":\"moved\"}]");
        assertThat(product(inspect(Map.of("zones", List.of("pack.com"))), "zones").status()).isEqualTo(ProductStatus.DOWN);
    }

    @Test
    void anOutageOfAZoneFeatureReachesTheProjectsWithZones() {
        api.put("/zones", "[{\"id\":\"z1\",\"name\":\"pack.com\",\"status\":\"active\"}]");
        statusComponents = "[{\"id\":\"d\",\"name\":\"Authoritative DNS\",\"status\":\"major_outage\"}]";

        assertThat(product(inspect(Map.of("zones", List.of("pack.com"))), "dns").status()).isEqualTo(ProductStatus.DOWN);
        // without a zone, DNS is not there
        assertThat(inspect(Map.of("workers", List.of("pack-loja"))).products()).extracting(ProductReport::product)
                .doesNotContain("dns");
    }

    @Test
    void aFeatureAZoneTurnsOnShowsOnlyWhereItIsOn() {
        api.put("/zones", "[{\"id\":\"z1\",\"name\":\"pack.com\",\"status\":\"active\"},"
                + "{\"id\":\"z2\",\"name\":\"blog.com\",\"status\":\"active\"}]");
        api.put("/zones/z1/argo/smart_routing", "{\"id\":\"smart_routing\",\"value\":\"on\"}");
        api.put("/zones/z2/argo/smart_routing", "{\"id\":\"smart_routing\",\"value\":\"off\"}");

        ProductReport argo = product(inspect(Map.of("zones", List.of("pack.com", "blog.com"))), "argo-smart-routing");

        assertThat(argo.resources()).containsExactly("pack.com");
        api.put("/zones/z1/argo/smart_routing", "{\"id\":\"smart_routing\",\"value\":\"off\"}");
        assertThat(inspect(Map.of("zones", List.of("pack.com", "blog.com"))).products()).extracting(ProductReport::product)
                .doesNotContain("argo-smart-routing");
    }

    @Test
    void whatAZoneHoldsIsTickedAndReadByItsState() {
        api.put("/zones", "[{\"id\":\"z1\",\"name\":\"pack.com\",\"status\":\"active\"}]");
        api.put("/zones/z1/healthchecks", "[{\"name\":\"api-check\",\"status\":\"unhealthy\"}]");

        ProductReport checks = product(inspect(Map.of("health-checks", List.of("api-check"))), "health-checks");

        assertThat(checks.status()).isEqualTo(ProductStatus.DOWN);
        assertThat(checks.detail()).isEqualTo(Detail.of("detail.resource-state", "api-check", "unhealthy"));
    }
}
