package com.leonycosta.ward.config;

import org.springframework.http.client.JdkClientHttpRequestFactory;

import java.net.http.HttpClient;
import java.time.Duration;

// Chamadas HTTP de saída (GitHub no login, Resend, Discord) sempre com tempo limite: sem ele, um serviço de fora
// travado seguraria o login ou o ciclo de verificação indefinidamente.
public final class ClienteHttp {

    public static final Duration TEMPO_LIMITE = Duration.ofSeconds(10);

    private ClienteHttp() {
    }

    // Para RestClient.Builder.requestFactory(...): o mesmo limite para conectar e para a resposta chegar
    public static JdkClientHttpRequestFactory comTempoLimite(Duration limite) {
        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(limite).build());
        fabrica.setReadTimeout(limite);
        return fabrica;
    }
}
