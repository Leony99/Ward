package com.leonycosta.ward.alerta;

import com.jayway.jsonpath.JsonPath;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// E-mail pelo Resend: o servidor falso faz o papel da API do Resend.
class NotificadorEmailTest {

    private MockWebServer resend;
    private NotificadorEmail notificador;

    @BeforeEach
    void ligar() throws Exception {
        resend = new MockWebServer();
        resend.start();
        String baseUrl = resend.url("/").toString().replaceAll("/$", "");
        notificador = new NotificadorEmail(RestClient.builder(), baseUrl, "chave-resend", "Ward <ward@teste.com>",
                "https://ward.teste");
    }

    @AfterEach
    void desligar() {
        resend.close();
    }

    private static MensagemAlerta queda() {
        // 13:05 UTC = 10:05 em São Paulo
        return new MensagemAlerta(TipoAlerta.CAIU, "Pack", "Pack API", "https://api.pack.com/saude", 503, null,
                Instant.parse("2026-11-19T13:05:00Z"), null);
    }

    @Test
    void enviaParaResendComBearerEAssuntoDeQueda() throws Exception {
        resend.enqueue(new MockResponse.Builder().code(200).body("{\"id\":\"1\"}").build());

        notificador.enviar("leony@teste.com", queda());

        RecordedRequest pedido = resend.takeRequest();
        assertThat(pedido.getMethod()).isEqualTo("POST");
        assertThat(pedido.getUrl().encodedPath()).isEqualTo("/emails");
        assertThat(pedido.getHeaders().get("Authorization")).isEqualTo("Bearer chave-resend");
        String corpo = pedido.getBody().utf8();
        assertThat(JsonPath.<String>read(corpo, "$.from")).isEqualTo("Ward <ward@teste.com>");
        assertThat(JsonPath.<List<String>>read(corpo, "$.to")).containsExactly("leony@teste.com");
        assertThat(JsonPath.<String>read(corpo, "$.subject")).isEqualTo("[Ward] Pack API caiu — Pack");
        String texto = JsonPath.read(corpo, "$.text");
        assertThat(texto).contains("https://api.pack.com/saude", "503", "19/11 10:05", "https://ward.teste");
    }

    @Test
    void voltaTrazQuantoTempoFicouFora() throws Exception {
        resend.enqueue(new MockResponse.Builder().code(200).build());
        MensagemAlerta voltou = new MensagemAlerta(TipoAlerta.VOLTOU, "Pack", "Pack API", "https://api.pack.com/saude",
                200, null, Instant.parse("2026-11-19T13:12:00Z"), Duration.ofMinutes(7));

        notificador.enviar("leony@teste.com", voltou);

        String corpo = resend.takeRequest().getBody().utf8();
        assertThat(JsonPath.<String>read(corpo, "$.subject")).isEqualTo("[Ward] Pack API voltou — Pack");
        assertThat(JsonPath.<String>read(corpo, "$.text")).contains("7 min");
    }

    @Test
    void testeTemAssuntoProprio() throws Exception {
        resend.enqueue(new MockResponse.Builder().code(200).build());

        notificador.enviar("leony@teste.com", new MensagemAlerta(TipoAlerta.TESTE, "Pack", null, null, null, null,
                Instant.parse("2026-11-19T13:00:00Z"), null));

        assertThat(JsonPath.<String>read(resend.takeRequest().getBody().utf8(), "$.subject"))
                .isEqualTo("[Ward] Teste de alerta — Pack");
    }

    @Test
    void respostaQuatrocentosLancaFalhaNoEnvio() {
        resend.enqueue(new MockResponse.Builder().code(403).body("{\"message\":\"domínio não verificado\"}").build());

        assertThatThrownBy(() -> notificador.enviar("leony@teste.com", queda()))
                .isInstanceOf(FalhaNoEnvio.class)
                .hasMessageContaining("403");
    }

    @Test
    void semChaveLancaFalhaNoEnvioSemChamar() {
        NotificadorEmail semChave = new NotificadorEmail(RestClient.builder(), resend.url("/").toString(), "",
                "Ward <ward@teste.com>", "https://ward.teste");

        assertThatThrownBy(() -> semChave.enviar("leony@teste.com", queda())).isInstanceOf(FalhaNoEnvio.class);
        assertThat(resend.getRequestCount()).isZero();
    }
}
