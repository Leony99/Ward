package com.leonycosta.ward.alert;

import com.jayway.jsonpath.JsonPath;
import com.leonycosta.ward.config.Languages;
import com.leonycosta.ward.support.TestMessages;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Discord: a POST to the channel's webhook, with an "embed" (the message's colored card).
class DiscordNotifierTest {

    private MockWebServer discord;
    private final DiscordNotifier notifier = new DiscordNotifier(RestClient.builder(),
            new AlertText(TestMessages.messageSource()), "https://ward.test");

    @BeforeEach
    void start() throws Exception {
        discord = new MockWebServer();
        discord.start();
    }

    @AfterEach
    void stop() {
        discord.close();
    }

    private String webhook() {
        return discord.url("/api/webhooks/123/abc").toString();
    }

    @Test
    void sendsARedEmbedOnOutage() throws Exception {
        discord.enqueue(new MockResponse.Builder().code(204).build());

        notifier.send(webhook(), new AlertMessage(AlertType.DOWN, "Pack", "Pack API", "https://api.pack.com",
                null, "timed out", Instant.parse("2026-11-19T13:05:00Z"), null, Locale.ENGLISH));

        String body = discord.takeRequest().getBody().utf8();
        assertThat(JsonPath.<Integer>read(body, "$.embeds[0].color")).isEqualTo(16739201);   // #ff6b81
        assertThat(JsonPath.<String>read(body, "$.embeds[0].title")).isEqualTo("Pack API is down — Pack");
        assertThat(JsonPath.<String>read(body, "$.embeds[0].description")).contains("timed out", "Nov 19, 10:05");
    }

    @Test
    void writesInTheOwnersLanguage() throws Exception {
        discord.enqueue(new MockResponse.Builder().code(204).build());

        notifier.send(webhook(), new AlertMessage(AlertType.DOWN, "Pack", "Pack API", "https://api.pack.com",
                null, "timed out", Instant.parse("2026-11-19T13:05:00Z"), null, Languages.PT_BR));

        String body = discord.takeRequest().getBody().utf8();
        assertThat(JsonPath.<String>read(body, "$.embeds[0].title")).isEqualTo("Pack API caiu — Pack");
        assertThat(JsonPath.<String>read(body, "$.embeds[0].description"))
                .contains("Motivo: tempo esgotado", "Quando: 19/11 10:05", "Painel: https://ward.test");
    }

    @Test
    void sendsAMintEmbedOnRecovery() throws Exception {
        discord.enqueue(new MockResponse.Builder().code(204).build());

        notifier.send(webhook(), new AlertMessage(AlertType.RECOVERED, "Pack", "Pack API", "https://api.pack.com",
                200, null, Instant.parse("2026-11-19T13:12:00Z"), Duration.ofMinutes(7), Locale.ENGLISH));

        String body = discord.takeRequest().getBody().utf8();
        assertThat(JsonPath.<Integer>read(body, "$.embeds[0].color")).isEqualTo(10289096);   // #9cffc8
        assertThat(JsonPath.<String>read(body, "$.embeds[0].description")).contains("7 min");
    }

    @Test
    void discordErrorThrowsDeliveryFailedWithoutExposingTheWebhook() {
        discord.enqueue(new MockResponse.Builder().code(404).body("{\"message\":\"Unknown Webhook\"}").build());

        assertThatThrownBy(() -> notifier.send(webhook(), new AlertMessage(AlertType.TEST, "Pack", null, null,
                null, null, Instant.now(), null, Locale.ENGLISH)))
                .isInstanceOf(DeliveryFailedException.class)
                .hasMessageContaining("404")
                .message().doesNotContain("/api/webhooks/123/abc");
    }
}
