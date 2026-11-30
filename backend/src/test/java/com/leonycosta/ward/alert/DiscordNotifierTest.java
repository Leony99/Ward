package com.leonycosta.ward.alert;

import com.jayway.jsonpath.JsonPath;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Discord: a POST to the channel's webhook, with an "embed" (the message's card) colored by the notice's tone.
class DiscordNotifierTest {

    private MockWebServer discord;
    private final DiscordNotifier notifier = new DiscordNotifier(RestClient.builder());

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

    private static Notice notice(Notice.Tone tone) {
        return new Notice("Shop — API went down · check of 06:00", List.of("✕ API · HTTP 503", "✓ Site · 200 · 180 ms"),
                tone);
    }

    private int colorSentFor(Notice.Tone tone) throws Exception {
        discord.enqueue(new MockResponse.Builder().code(204).build());
        notifier.send(webhook(), notice(tone));
        return JsonPath.read(discord.takeRequest().getBody().utf8(), "$.embeds[0].color");
    }

    @Test
    void sendsTheTitleAndTheLines() throws Exception {
        discord.enqueue(new MockResponse.Builder().code(204).build());

        notifier.send(webhook(), notice(Notice.Tone.BAD));

        String body = discord.takeRequest().getBody().utf8();
        assertThat(JsonPath.<String>read(body, "$.username")).isEqualTo("Ward");
        assertThat(JsonPath.<String>read(body, "$.embeds[0].title")).isEqualTo("Shop — API went down · check of 06:00");
        // a zero-width first line: Discord does not trim it, so the lines start one line under the title
        assertThat(JsonPath.<String>read(body, "$.embeds[0].description"))
                .isEqualTo("​\n✕ API · HTTP 503\n✓ Site · 200 · 180 ms");
    }

    @Test
    void colorFollowsTheTone() throws Exception {
        assertThat(colorSentFor(Notice.Tone.BAD)).isEqualTo(0xff6b81);
        assertThat(colorSentFor(Notice.Tone.GOOD)).isEqualTo(0x9cffc8);
        assertThat(colorSentFor(Notice.Tone.INFO)).isEqualTo(0x62f0ff);
    }

    @Test
    void discordErrorThrowsDeliveryFailedWithoutExposingTheWebhook() {
        discord.enqueue(new MockResponse.Builder().code(404).body("{\"message\":\"Unknown Webhook\"}").build());

        assertThatThrownBy(() -> notifier.send(webhook(), notice(Notice.Tone.INFO)))
                .isInstanceOf(DeliveryFailedException.class)
                .hasMessageContaining("404")
                .message().doesNotContain("/api/webhooks/123/abc");
    }
}
