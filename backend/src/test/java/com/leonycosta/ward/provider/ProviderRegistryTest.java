package com.leonycosta.ward.provider;

import com.leonycosta.ward.support.ApiResponse;
import com.leonycosta.ward.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// The providers Ward can connect to: one Spring bean each (Google Cloud, Cloudflare). In the tests, also fake ones
// (see FakeProvider).
class ProviderRegistryTest extends IntegrationTest {

    @Autowired
    ProviderRegistry registry;

    @Test
    void listsTheAvailableProvidersSortedByName() {
        ApiResponse r = get("/api/providers", asUser(newUser())).expect(200);

        assertThat(r.list("$[*].key")).containsExactly("cloudflare", "fake", "google-cloud", "fake-key", "fake-two", "fake-pick");
        assertThat(r.list("$[*].name")).containsExactly("Cloudflare", "Fake Cloud", "Google Cloud", "Keyed Cloud", "Other Cloud", "Picked Cloud");
        assertThat(r.list("$[*].needsCredentials")).containsExactly("true", "false", "true", "true", "false", "true");
        assertThat(r.list("$[*].choosesResources")).containsExactly("true", "false", "false", "false", "false", "true");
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
