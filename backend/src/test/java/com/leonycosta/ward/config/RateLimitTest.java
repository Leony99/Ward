package com.leonycosta.ward.config;

import com.leonycosta.ward.support.ApiResponse;
import com.leonycosta.ward.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;

// The calls that make Ward reach out to someone else (a provider, a mail or a Discord server, a database) have a
// limit per person, so Ward cannot be used to hammer them: try passwords, flood an inbox, or keep the checks of
// everyone else waiting. And what a person sends has a size limit.
class RateLimitTest extends IntegrationTest {

    @Test
    void checkingKeysHasALimitPerPerson() {
        UUID user = newUser();
        for (int i = 0; i < RateLimiter.Action.VALIDATE_KEY.most; i++) {
            post("/api/providers/fake-key/validate", body("credentials", "good"), asUser(user)).expect(200);
        }

        ApiResponse r = post("/api/providers/fake-key/validate", body("credentials", "good"), asUser(user)).expect(429);

        assertThat(r.str("$.detail")).startsWith("Too many tries");
        // someone else is not held back
        post("/api/providers/fake-key/validate", body("credentials", "good"), asUser(newUser())).expect(200);
    }

    @Test
    void sendingTestsHasALimitPerPerson() {
        UUID user = newUser();
        String project = post("/api/projects", body("schedule", defaultSchedule(), "name", "P", "description", null,
                "providers", List.of()), asUser(user)).expect(201).str("$.id");
        for (int i = 0; i < RateLimiter.Action.SEND_TEST.most; i++) {
            // no channel saved yet: refused, but it still counts
            assertThat(post("/api/projects/" + project + "/channels/DISCORD/test", null, asUser(user)).status()).isNotEqualTo(429);
        }

        post("/api/projects/" + project + "/channels/DISCORD/test", null, asUser(user)).expect(429);
    }

    @Test
    void checkingNowHasALimitPerPerson() {
        UUID user = newUser();
        String project = post("/api/projects", body("schedule", defaultSchedule(), "name", "P", "description", null,
                "providers", List.of()), asUser(user)).expect(201).str("$.id");
        for (int i = 0; i < RateLimiter.Action.CHECK_NOW.most; i++) {
            assertThat(post("/api/projects/" + project + "/check", null, asUser(user)).status()).isNotEqualTo(429);
        }

        post("/api/projects/" + project + "/check", null, asUser(user)).expect(429);
    }

    @Test
    void listingResourcesHasALimitPerPerson() {
        UUID user = newUser();
        String project = post("/api/projects", body("schedule", defaultSchedule(), "name", "P", "description", null,
                "providers", List.of()), asUser(user)).expect(201).str("$.id");
        for (int i = 0; i < RateLimiter.Action.LIST_RESOURCES.most; i++) {
            assertThat(get("/api/projects/" + project + "/providers/fake-pick/resources", asUser(user)).status()).isNotEqualTo(429);
        }

        get("/api/projects/" + project + "/providers/fake-pick/resources", asUser(user)).expect(429);
    }

    @Test
    void aKeyTooLongIsRefusedBeforeReachingTheProvider() {
        ApiResponse r = post("/api/providers/fake-key/validate", body("credentials", "x".repeat(20_001)), asUser(newUser()));

        assertThat(r.status()).isEqualTo(400);
    }

    @Test
    void tooManyTickedResourcesAreRefused() {
        UUID user = newUser();
        List<String> many = java.util.stream.IntStream.range(0, 501).mapToObj(i -> "r" + i).toList();

        ApiResponse r = post("/api/projects", body("schedule", defaultSchedule(), "name", "P", "description", null,
                "providers", List.of(Map.of("provider", "fake-pick", "credentials", "good",
                        "resources", Map.of("thing", many)))), asUser(user));

        assertThat(r.status()).isEqualTo(400);
    }

    @Test
    void aBodyOverTheLimitIsRefusedWithoutBeingRead() {
        ApiResponse r = perform(MockMvcRequestBuilders.post("/api/providers/fake-key/validate")
                .with(asUser(newUser())).with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"credentials\":\"" + "x".repeat(300_000) + "\"}"));

        assertThat(r.status()).isEqualTo(413);
    }
}
