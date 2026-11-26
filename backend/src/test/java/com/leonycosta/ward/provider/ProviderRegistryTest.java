package com.leonycosta.ward.provider;

import com.leonycosta.ward.support.ApiResponse;
import com.leonycosta.ward.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// The providers Ward can connect to: one Spring bean each. In the tests, two fake ones (see FakeProvider).
class ProviderRegistryTest extends IntegrationTest {

    @Autowired
    ProviderRegistry registry;

    @Test
    void listsTheAvailableProvidersSortedByName() {
        ApiResponse r = get("/api/providers", asUser(newUser())).expect(200);

        assertThat(r.list("$[*].key")).containsExactly("fake", "google-cloud", "fake-key", "fake-two");
        assertThat(r.list("$[*].name")).containsExactly("Fake Cloud", "Google Cloud", "Keyed Cloud", "Other Cloud");
        assertThat(r.list("$[*].needsCredentials")).containsExactly("false", "true", "true", "false");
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
