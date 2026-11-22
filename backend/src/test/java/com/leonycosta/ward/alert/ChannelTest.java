package com.leonycosta.ward.alert;

import com.leonycosta.ward.support.ApiResponse;
import com.leonycosta.ward.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// Where each project sends alerts: e-mail and Discord work; WhatsApp shows up, but cannot be turned on.
class ChannelTest extends IntegrationTest {

    private static final String WEBHOOK = "https://discord.com/api/webhooks/123456789/abcDEF-xyz_9";

    @Autowired
    JdbcTemplate jdbc;

    private String newProject(UUID user) {
        return post("/api/projects", body("schedule", defaultSchedule(), "name", "Pack", "description", null,
                "components", List.of(body("name", "Site", "providerLabel", null, "url", null))), asUser(user))
                .expect(201).str("$.id");
    }

    private static Map<String, Object> channel(String type, boolean active, String target) {
        return body("type", type, "active", active, "target", target);
    }

    private ApiResponse save(UUID user, String project, List<Map<String, Object>> channels) {
        return put("/api/projects/" + project + "/channels", channels, asUser(user));
    }

    private String emailOf(UUID user) {
        return get("/api/me", asUser(user)).expect(200).str("$.email");
    }

    @Test
    void withoutSettingsReturnsTheThreeWithTheAccountEmail() {
        UUID user = newUser();
        String project = newProject(user);

        ApiResponse r = get("/api/projects/" + project + "/channels", asUser(user)).expect(200);

        assertThat(r.list("$[*].type")).containsExactly("EMAIL", "DISCORD", "WHATSAPP");
        assertThat(r.list("$[*].active")).containsOnly("false");
        assertThat(r.str("$[0].maskedTarget")).isEqualTo(emailOf(user));
        assertThat(r.str("$[1].maskedTarget")).isNull();
        assertThat(r.list("$[*].available")).containsExactly("true", "true", "false");
    }

    @Test
    void turnsOnEmailAndDiscord() {
        UUID user = newUser();
        String project = newProject(user);

        ApiResponse r = save(user, project, List.of(
                channel("EMAIL", true, "alerts@test.com"),
                channel("DISCORD", true, WEBHOOK))).expect(200);

        assertThat(r.list("$[*].active")).containsExactly("true", "true", "false");
        assertThat(r.str("$[0].maskedTarget")).isEqualTo("alerts@test.com");
    }

    @Test
    void activeWhatsappGives400() {
        UUID user = newUser();
        String project = newProject(user);

        save(user, project, List.of(channel("WHATSAPP", true, "+5521999990000"))).expect(400);
    }

    @Test
    void invalidEmailComesBackInTheRequestLanguage() {
        UUID user = newUser();
        String project = newProject(user);

        ApiResponse english = save(user, project, List.of(channel("EMAIL", true, "nope"))).expect(400);
        ApiResponse portuguese = put("/api/projects/" + project + "/channels", List.of(channel("EMAIL", true, "nope")),
                inPortuguese(asUser(user))).expect(400);

        assertThat(english.str("$.detail")).isEqualTo("Invalid e-mail.");
        assertThat(portuguese.str("$.detail")).isEqualTo("E-mail inválido.");
    }

    @Test
    void discordWithANonDiscordUrlGives400() {
        UUID user = newUser();
        String project = newProject(user);

        save(user, project, List.of(channel("DISCORD", true, "https://example.com/api/webhooks/1/abc"))).expect(400);
        save(user, project, List.of(channel("DISCORD", true, "http://discord.com/api/webhooks/1/abc"))).expect(400);
    }

    @Test
    void acceptsWebhooksFromDiscordTestBuildsAndThreads() {
        UUID user = newUser();
        String project = newProject(user);

        // Discord PTB and Canary (test builds of the app) and a webhook that posts to a thread of the channel
        save(user, project, List.of(channel("DISCORD", true, "https://ptb.discord.com/api/webhooks/1/abc"))).expect(200);
        save(user, project, List.of(channel("DISCORD", true, "https://canary.discord.com/api/webhooks/1/abc"))).expect(200);
        save(user, project, List.of(channel("DISCORD", true, "https://discord.com/api/webhooks/1/abc?thread_id=123"))).expect(200);
    }

    @Test
    void rejectsSubdomainOrParameterThatAreNotDiscords() {
        UUID user = newUser();
        String project = newProject(user);

        save(user, project, List.of(channel("DISCORD", true, "https://evil.discord.com/api/webhooks/1/abc"))).expect(400);
        save(user, project, List.of(channel("DISCORD", true, "https://discord.com/api/webhooks/1/abc?redirect=x"))).expect(400);
    }

    @Test
    void activeDiscordWithoutWebhookGives400() {
        UUID user = newUser();
        String project = newProject(user);

        save(user, project, List.of(channel("DISCORD", true, null))).expect(400);
    }

    // each item of the list is validated (@NotNull type, @Size target), not only the list
    @Test
    void invalidItemOfTheListGives400() {
        UUID user = newUser();
        String project = newProject(user);

        save(user, project, List.of(channel(null, true, "alerts@test.com"))).expect(400);
        save(user, project, List.of(channel("EMAIL", true, "a".repeat(501) + "@test.com"))).expect(400);
    }

    @Test
    void invalidEmailGives400() {
        UUID user = newUser();
        String project = newProject(user);

        save(user, project, List.of(channel("EMAIL", true, "not-an-email"))).expect(400);
    }

    @Test
    void savedDiscordComesBackMaskedAndEncryptedInTheDatabase() {
        UUID user = newUser();
        String project = newProject(user);

        ApiResponse r = save(user, project, List.of(channel("DISCORD", true, WEBHOOK))).expect(200);

        assertThat(r.str("$[1].maskedTarget")).isEqualTo("…/" + WEBHOOK.substring(WEBHOOK.length() - 6));
        assertThat(r.body()).doesNotContain("abcDEF");
        byte[] stored = jdbc.queryForObject(
                "select encrypted_target from alert_channel where project_id = ?::uuid and type = 'DISCORD'",
                byte[].class, project);
        assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain("discord").doesNotContain("abcDEF");
    }

    @Test
    void nullTargetKeepsThePreviousOne() {
        UUID user = newUser();
        String project = newProject(user);
        save(user, project, List.of(channel("DISCORD", true, WEBHOOK))).expect(200);

        // the screen does not know the saved webhook: turning it off and on again sends a null target
        save(user, project, List.of(channel("DISCORD", false, null))).expect(200);
        ApiResponse r = save(user, project, List.of(channel("DISCORD", true, null))).expect(200);

        assertThat(r.str("$[1].active")).isEqualTo("true");
        assertThat(r.str("$[1].maskedTarget")).isEqualTo("…/" + WEBHOOK.substring(WEBHOOK.length() - 6));
    }

    @Test
    void blankEmailFallsBackToTheAccountEmail() {
        UUID user = newUser();
        String project = newProject(user);
        save(user, project, List.of(channel("EMAIL", true, "other@test.com"))).expect(200);

        ApiResponse r = save(user, project, List.of(channel("EMAIL", true, ""))).expect(200);

        assertThat(r.str("$[0].maskedTarget")).isEqualTo(emailOf(user));
    }

    @Test
    void anotherUsersChannelsGive404() {
        String project = newProject(newUser());
        UUID intruder = newUser();

        get("/api/projects/" + project + "/channels", asUser(intruder)).expect(404);
        save(intruder, project, List.of(channel("EMAIL", true, null))).expect(404);
        post("/api/projects/" + project + "/channels/EMAIL/test", null, asUser(intruder)).expect(404);
    }

    @Test
    void testingAnInactiveChannelGives400() {
        UUID user = newUser();
        String project = newProject(user);

        ApiResponse r = post("/api/projects/" + project + "/channels/DISCORD/test", null, asUser(user)).expect(400);

        assertThat(r.str("$.detail")).isNotBlank();
    }

    @Test
    void deletingTheProjectRemovesTheChannels() {
        UUID user = newUser();
        String project = newProject(user);
        save(user, project, List.of(channel("EMAIL", true, null))).expect(200);

        delete("/api/projects/" + project, asUser(user)).expect(204);

        assertThat(jdbc.queryForObject("select count(*) from alert_channel where project_id = ?::uuid",
                Integer.class, project)).isZero();
    }
}
