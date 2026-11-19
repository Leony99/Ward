package com.leonycosta.ward.alerta;

import com.jayway.jsonpath.JsonPath;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Discord: um POST no webhook do canal, com um "embed" (o cartão colorido da mensagem).
class NotificadorDiscordTest {

    private MockWebServer discord;
    private final NotificadorDiscord notificador = new NotificadorDiscord(RestClient.builder(), "https://ward.teste");

    @BeforeEach
    void ligar() throws Exception {
        discord = new MockWebServer();
        discord.start();
    }

    @AfterEach
    void desligar() {
        discord.close();
    }

    private String webhook() {
        return discord.url("/api/webhooks/123/abc").toString();
    }

    @Test
    void enviaEmbedVermelhoNaQueda() throws Exception {
        discord.enqueue(new MockResponse.Builder().code(204).build());

        notificador.enviar(webhook(), new MensagemAlerta(TipoAlerta.CAIU, "Pack", "Pack API", "https://api.pack.com",
                null, "tempo esgotado", Instant.parse("2026-11-19T13:05:00Z"), null));

        String corpo = discord.takeRequest().getBody().utf8();
        assertThat(JsonPath.<Integer>read(corpo, "$.embeds[0].color")).isEqualTo(16739201);   // #ff6b81
        assertThat(JsonPath.<String>read(corpo, "$.embeds[0].title")).isEqualTo("Pack API caiu — Pack");
        assertThat(JsonPath.<String>read(corpo, "$.embeds[0].description")).contains("tempo esgotado", "19/11 10:05");
    }

    @Test
    void enviaEmbedMentaNaVolta() throws Exception {
        discord.enqueue(new MockResponse.Builder().code(204).build());

        notificador.enviar(webhook(), new MensagemAlerta(TipoAlerta.VOLTOU, "Pack", "Pack API", "https://api.pack.com",
                200, null, Instant.parse("2026-11-19T13:12:00Z"), Duration.ofMinutes(7)));

        String corpo = discord.takeRequest().getBody().utf8();
        assertThat(JsonPath.<Integer>read(corpo, "$.embeds[0].color")).isEqualTo(10289096);   // #9cffc8
        assertThat(JsonPath.<String>read(corpo, "$.embeds[0].description")).contains("7 min");
    }

    @Test
    void erroDoDiscordLancaFalhaNoEnvioSemExporOWebhook() {
        discord.enqueue(new MockResponse.Builder().code(404).body("{\"message\":\"Unknown Webhook\"}").build());

        assertThatThrownBy(() -> notificador.enviar(webhook(), new MensagemAlerta(TipoAlerta.TESTE, "Pack", null, null,
                null, null, Instant.now(), null)))
                .isInstanceOf(FalhaNoEnvio.class)
                .hasMessageContaining("404")
                .message().doesNotContain("/api/webhooks/123/abc");
    }
}
