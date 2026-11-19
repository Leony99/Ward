package com.leonycosta.ward.auth;

import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// A busca dos e-mails no GitHub (GET /user/emails) durante o login. O servidor falso faz o papel do GitHub.
class UsuarioOAuth2ServiceTest {

    private MockWebServer github;

    @BeforeEach
    void ligar() throws Exception {
        github = new MockWebServer();
        github.start();
    }

    @AfterEach
    void desligar() {
        github.close();
    }

    private UsuarioOAuth2Service servico(Duration tempoLimite) {
        String baseUrl = github.url("/").toString().replaceAll("/$", "");
        return new UsuarioOAuth2Service(null, RestClient.builder(), baseUrl, tempoLimite);
    }

    @Test
    void buscaOsEmailsComOTokenDoLogin() throws Exception {
        github.enqueue(new MockResponse.Builder().code(200).addHeader("Content-Type", "application/json")
                .body("[{\"email\":\"leony@x.com\",\"primary\":true,\"verified\":true}]").build());

        List<Map<String, Object>> emails = servico(Duration.ofSeconds(5)).buscarEmails("token-do-github");

        assertThat(emails).hasSize(1);
        assertThat(github.takeRequest().getHeaders().get("Authorization")).isEqualTo("Bearer token-do-github");
    }

    @Test
    void githubQueNaoRespondeNaoTravaOLogin() {
        github.enqueue(new MockResponse.Builder().code(200).headersDelay(5, TimeUnit.SECONDS).body("[]").build());
        long inicio = System.nanoTime();

        assertThatThrownBy(() -> servico(Duration.ofMillis(300)).buscarEmails("token"))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .extracting(e -> ((OAuth2AuthenticationException) e).getError().getErrorCode())
                .isEqualTo("github_indisponivel");
        assertThat(Duration.ofNanos(System.nanoTime() - inicio)).isLessThan(Duration.ofSeconds(2));
    }
}
