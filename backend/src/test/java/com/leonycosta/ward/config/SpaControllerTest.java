package com.leonycosta.ward.config;

import com.leonycosta.ward.support.IntegrationTest;
import com.leonycosta.ward.support.Resposta;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// As telas (o build do frontend) ficam em static/ dentro do jar. As rotas do React (/, /entrar) não são
// arquivos, então o Spring precisa devolver o index.html para elas; o React decide o que mostrar.
// Nos testes, o index.html de mentira está em src/test/resources/static.
class SpaControllerTest extends IntegrationTest {

    private String paginaServida(String caminho) throws Exception {
        MvcResult r = mvc.perform(MockMvcRequestBuilders.get(caminho)).andReturn();
        // forward: o MockMvc não executa o encaminhamento, só diz para onde iria
        return r.getResponse().getForwardedUrl() != null
                ? r.getResponse().getForwardedUrl()
                : r.getResponse().getContentAsString();
    }

    @Test
    void raizDevolveOIndex() throws Exception {
        assertThat(paginaServida("/")).contains("index.html");
    }

    @Test
    void entrarDevolveOIndex() throws Exception {
        assertThat(paginaServida("/entrar")).isEqualTo("/index.html");
    }

    @Test
    void outraRotaDoFrontDevolveOIndex() throws Exception {
        assertThat(paginaServida("/qualquer-tela")).isEqualTo("/index.html");
    }

    @Test
    void arquivoQueNaoExisteDa404() throws Exception {
        int status = mvc.perform(MockMvcRequestBuilders.get("/assets/nao-existe.js")).andReturn().getResponse().getStatus();

        assertThat(status).isEqualTo(404);
    }

    @Test
    void apiInexistenteNuncaDevolveOIndex() {
        // sem login: 401 em JSON
        Resposta semLogin = get("/api/nao-existe", null);
        assertThat(semLogin.status()).isEqualTo(401);
        assertThat(semLogin.corpo()).doesNotContain("tela-de-teste");

        // com login: 404, e não a tela
        UUID usuario = novoUsuario();
        Resposta comLogin = get("/api/nao-existe", comoUsuario(usuario));
        assertThat(comLogin.status()).isEqualTo(404);
        assertThat(comLogin.corpo()).doesNotContain("tela-de-teste");
    }

    @Test
    void rotasDoSpringNaoViramTela() throws Exception {
        MvcResult r = mvc.perform(MockMvcRequestBuilders.get("/interno/verificar")).andReturn();

        assertThat(r.getResponse().getForwardedUrl()).isNull();
    }
}
