package com.leonycosta.ward.auth;

import com.leonycosta.ward.support.IntegrationTest;
import com.leonycosta.ward.support.Resposta;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;

// A tela precisa receber o cookie XSRF-TOKEN num GET para conseguir fazer POST (o csrf.spa() da SecurityConfig).
//
// Contexto separado de propósito: o csrf() do Spring Security Test troca para sempre o repositório de tokens
// do contexto em que é usado, e aí o cookie de verdade deixa de ser gravado. Aqui nenhum teste usa csrf(),
// então o caminho testado é o mesmo do navegador.
@TestPropertySource(properties = "ward.teste.contexto=cookie-xsrf")
class CookieXsrfTest extends IntegrationTest {

    private static RequestPostProcessor logado(UUID id) {
        return oauth2Login().attributes(a -> a.put(UsuarioLogado.ATRIBUTO, id.toString()));
    }

    private Cookie cookieXsrf(UUID id) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.get("/api/eu").with(logado(id)))
                .andReturn().getResponse().getCookie("XSRF-TOKEN");
    }

    @Test
    void getDaApiEntregaOCookieXsrfLegivelPelaTela() throws Exception {
        Cookie xsrf = cookieXsrf(novoUsuario());

        assertThat(xsrf).isNotNull();
        assertThat(xsrf.isHttpOnly()).isFalse();
    }

    @Test
    void postComCookieECabecalhoXsrfPassa() throws Exception {
        UUID id = novoUsuario();
        Cookie xsrf = cookieXsrf(id);

        Resposta r = executar(MockMvcRequestBuilders.post("/api/sair").cookie(xsrf)
                .header("X-XSRF-TOKEN", xsrf.getValue()).with(logado(id)));

        assertThat(r.status()).isEqualTo(204);
    }

    @Test
    void postComCookieMasSemCabecalhoDa403() throws Exception {
        UUID id = novoUsuario();
        Cookie xsrf = cookieXsrf(id);

        Resposta r = executar(MockMvcRequestBuilders.post("/api/sair").cookie(xsrf).with(logado(id)));

        assertThat(r.status()).isEqualTo(403);
    }
}
