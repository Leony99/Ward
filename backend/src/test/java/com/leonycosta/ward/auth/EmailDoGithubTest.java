package com.leonycosta.ward.auth;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

// O GitHub devolve vários e-mails da conta (GET /user/emails). O Ward usa o principal, e só se estiver verificado.
class EmailDoGithubTest {

    @Test
    void usaOPrincipalVerificado() {
        List<Map<String, Object>> emails = List.of(
                Map.of("email", "outro@x.com", "primary", false, "verified", true),
                Map.of("email", "principal@x.com", "primary", true, "verified", true));

        assertThat(UsuarioOAuth2Service.emailPrincipalVerificado(emails)).contains("principal@x.com");
    }

    @Test
    void principalNaoVerificadoNaoServe() {
        List<Map<String, Object>> emails = List.of(
                Map.of("email", "outro@x.com", "primary", false, "verified", true),
                Map.of("email", "principal@x.com", "primary", true, "verified", false));

        assertThat(UsuarioOAuth2Service.emailPrincipalVerificado(emails)).isEmpty();
    }

    @Test
    void listaVaziaNaoTemEmail() {
        assertThat(UsuarioOAuth2Service.emailPrincipalVerificado(List.of())).isEmpty();
    }
}
