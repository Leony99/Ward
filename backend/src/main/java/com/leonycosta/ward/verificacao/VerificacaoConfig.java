package com.leonycosta.ward.verificacao;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;

// Monta o verificador HTTP: 10 s de limite para conectar e para a resposta chegar.
@Configuration
public class VerificacaoConfig {

    static final Duration TEMPO_LIMITE = Duration.ofSeconds(10);

    @Bean
    Clock relogio() {
        return Clock.systemUTC();
    }

    @Bean
    Verificador verificadorHttp(ProtecaoSsrf protecao, Clock relogio) {
        return new VerificadorHttp(protecao, TEMPO_LIMITE, relogio);
    }
}
