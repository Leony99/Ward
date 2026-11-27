package com.leonycosta.ward.provider;

import com.leonycosta.ward.support.ApiResponse;
import com.leonycosta.ward.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// The providers Ward can connect to: one Spring bean each (Google Cloud, Cloudflare, Neon). In the tests, also fake ones
// (see FakeProvider).
class ProviderRegistryTest extends IntegrationTest {

    @Autowired
    ProviderRegistry registry;

    @Test
    void listsTheAvailableProvidersSortedByName() {
        ApiResponse r = get("/api/providers", asUser(newUser())).expect(200);

        assertThat(r.list("$[*].key")).containsExactly("cloudflare", "fake", "google-cloud", "fake-key", "neon", "fake-two", "fake-pick");
        assertThat(r.list("$[*].name")).containsExactly("Cloudflare", "Fake Cloud", "Google Cloud", "Keyed Cloud", "Neon", "Other Cloud", "Picked Cloud");
        assertThat(r.list("$[*].needsCredentials")).containsExactly("true", "false", "true", "true", "true", "false", "true");
        assertThat(r.list("$[*].choosesResources")).containsExactly("true", "false", "false", "false", "false", "false", "true");
    }

    @Test
    void eachProviderSaysItsConnectionForm() {
        ApiResponse r = get("/api/providers", asUser(newUser())).expect(200);

        assertThat(r.list("$[*].connectionForm")).containsExactly(
                "READ_ONLY_KEY", "STATUS_PAGE", "READ_ONLY_KEY", "READ_ONLY_KEY", "DIRECT", "STATUS_PAGE", "READ_ONLY_KEY");
    }

    @Test
    void theCatalogListsWhatWardWatches() {
        ApiResponse r = get("/api/providers", asUser(newUser())).expect(200);

        String cloudflare = "$[?(@.key == 'cloudflare')].catalog";
        assertThat(r.list(cloudflare + ".statusPage")).containsExactly("https://www.cloudflarestatus.com");
        String workers = cloudflare + ".products[?(@.name == 'Cloudflare Workers')]";
        assertThat(r.list(workers + ".statusComponent")).containsExactly("Workers");
        // Cloudflare, the same as Google: a Worker has no state (exists = up); a Tunnel has one
        assertThat(r.list(workers + ".checks[*].code")).containsExactly("catalog.exists");
        assertThat(r.list(workers + ".states[*]")).isEmpty();
        String tunnel = cloudflare + ".products[?(@.name == 'Cloudflare Tunnel')]";
        assertThat(r.list(tunnel + ".states[?(@.value == 'healthy')].status")).containsExactly("UP");
        assertThat(r.list(tunnel + ".states[?(@.value == 'down')].status")).containsExactly("DOWN");

        String google = "$[?(@.key == 'google-cloud')].catalog";
        assertThat(r.list(google + ".everyProduct[*].code")).contains("catalog.google-billing-off");
        // with a state: its values and their colours; without: "exists" and an empty list of states
        String sql = google + ".products[?(@.name == 'Cloud SQL')]";
        assertThat(r.list(sql + ".states[?(@.value == 'RUNNABLE')].status")).containsExactly("UP");
        assertThat(r.list(sql + ".states[?(@.value == 'FAILED')].status")).containsExactly("DOWN");
        assertThat(r.list(google + ".products[?(@.name == 'Secret Manager')].checks[*].code")).containsExactly("catalog.exists");
        assertThat(r.list(google + ".products[?(@.name == 'Secret Manager')].states[*]")).isEmpty();

        String neon = "$[?(@.key == 'neon')].catalog";
        assertThat(r.list(neon + ".statusPage")).containsExactly("https://neonstatus.com");
        // Neon, the same as the others: the database has a state (its connection); Neon Auth and the Data API have none
        assertThat(r.list(neon + ".products[*].statusComponent")).containsExactly("Database Connectivity", "Managed Better Auth", "Data API");
        assertThat(r.list(neon + ".products[0].states[?(@.value == 'connected')].status")).containsExactly("UP");
        assertThat(r.list(neon + ".products[0].states[?(@.value == 'unreachable')].status")).containsExactly("DOWN");
        assertThat(r.list(neon + ".products[1].checks[*].code")).containsExactly("catalog.exists");
    }

    @Test
    void checkingAKeyThatReachesMoreThanTheProjectListsItsResources() {
        ApiResponse ok = post("/api/providers/fake-pick/validate", body("credentials", "good"), asUser(newUser()))
                .expect(200);

        assertThat(ok.list("$.resources.sites")).containsExactly("a", "b");
        assertThat(ok.list("$.resources.files")).containsExactly("x");
    }

    @Test
    void checksAKeyWithoutSavingIt() {
        UUID user = newUser();

        ApiResponse ok = post("/api/providers/fake-key/validate", body("credentials", "good"), asUser(user)).expect(200);
        ApiResponse bad = post("/api/providers/fake-key/validate", body("credentials", "nope"), asUser(user)).expect(200);

        assertThat(ok.str("$.account")).isEqualTo("acct");
        assertThat(ok.list("$.problems")).isEmpty();
        assertThat(bad.str("$.problems[0].code")).isEqualTo("key.invalid");
        post("/api/providers/nope/validate", body("credentials", "x"), asUser(user)).expect(404);
    }

    @Test
    void theListNeedsLogin() {
        get("/api/providers", null).expect(401);
    }

    @Test
    void findsByKey() {
        assertThat(registry.find("fake")).map(Provider::name).contains("Fake Cloud");
        assertThat(registry.find("nope")).isEmpty();
    }
}
