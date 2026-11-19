package com.leonycosta.ward.auth;

import com.leonycosta.ward.support.IntegrationTest;
import com.leonycosta.ward.support.Resposta;
import org.junit.jupiter.api.Test;
import jakarta.servlet.http.Cookie;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;


// Regras de acesso: a API exige login, o CSRF protege as escritas, e a saúde e a tela de login são públicas.
class SegurancaTest extends IntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void apiSemLoginDa401ComJsonENaoRedireciona() {
        Resposta r = get("/api/eu", null).esperar(401);

        assertThat(r.str("$.status")).isEqualTo("401");
        assertThat(r.str("$.title")).isEqualTo("Não autenticado");
    }

    @Test
    void respostaDe401DeclaraUtf8() throws Exception {
        // sem charset declarado, o Tomcat de verdade manda o "ã" de "Não autenticado" em ISO-8859-1
        var resposta = mvc.perform(MockMvcRequestBuilders.get("/api/eu")).andReturn().getResponse();

        assertThat(resposta.getCharacterEncoding()).isEqualToIgnoringCase("UTF-8");
        assertThat(resposta.getContentType()).containsIgnoringCase("charset=UTF-8");
    }

    @Test
    void euComLoginDevolveDados() {
        UUID id = novoUsuario();

        Resposta r = get("/api/eu", comoUsuario(id)).esperar(200);

        assertThat(r.str("$.id")).isEqualTo(id.toString());
        assertThat(r.str("$.email")).endsWith("@teste.com");
        assertThat(r.str("$.nome")).isEqualTo("Usuário Teste");
    }

    @Test
    void sessaoDeUsuarioQueNaoExisteMaisDa401() {
        // a sessão continua viva, mas o usuário foi apagado do banco: a tela deve voltar para o login, não dar 500
        Resposta r = get("/api/eu", comoUsuario(UUID.randomUUID()));

        assertThat(r.status()).isEqualTo(401);
    }

    @Test
    void postSemCsrfDa403() {
        UUID id = novoUsuario();

        Resposta r = executar(MockMvcRequestBuilders.post("/api/sair")
                .with(oauth2Login().attributes(a -> a.put(UsuarioLogado.ATRIBUTO, id.toString()))));

        assertThat(r.status()).isEqualTo(403);
    }

    @Test
    void livenessSemLogin() {
        get("/actuator/health/liveness", null).esperar(200);
    }

    @Test
    void paginaEntrarNaoExigeLogin() {
        // a SPA só existe a partir da Tarefa 11: até lá a página dá 404, mas nunca 401 nem redirecionamento
        assertThat(get("/entrar", null).status()).isNotIn(401, 302);
    }

    @Test
    void inicioDoLoginRedirecionaParaOGithub() {
        Resposta r = executar(MockMvcRequestBuilders.get("/oauth2/authorization/github"));

        assertThat(r.status()).isEqualTo(302);
    }

    @Test
    void sairApagaASessaoDoBanco() throws Exception {
        UUID id = novoUsuario();
        // iniciar o login guarda o pedido ao GitHub na sessão: isso cria uma sessão de verdade no PostgreSQL
        Cookie cookie = mvc.perform(MockMvcRequestBuilders.get("/oauth2/authorization/github"))
                .andReturn().getResponse().getCookie("SESSION");
        assertThat(cookie).isNotNull();
        String sessaoId = new String(Base64.getDecoder().decode(cookie.getValue()));
        assertThat(sessoesComId(sessaoId)).isEqualTo(1);

        Resposta r = executar(MockMvcRequestBuilders.post("/api/sair").cookie(cookie).with(comoUsuario(id)));

        assertThat(r.status()).isEqualTo(204);
        assertThat(sessoesComId(sessaoId)).isZero();
    }

    private int sessoesComId(String sessaoId) {
        return jdbc.queryForObject("select count(*) from spring_session where session_id = ?", Integer.class, sessaoId);
    }
}
