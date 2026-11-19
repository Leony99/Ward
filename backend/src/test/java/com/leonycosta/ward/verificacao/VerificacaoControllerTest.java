package com.leonycosta.ward.verificacao;

import com.leonycosta.ward.support.IntegrationTest;
import com.leonycosta.ward.support.Resposta;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import static org.assertj.core.api.Assertions.assertThat;

// POST /interno/verificar: o Cloud Scheduler chama a cada minuto, com a chave no cabeçalho X-Ward-Chave.
// Não usa login nem CSRF (quem chama é um robô), então a chave é a única proteção.
class VerificacaoControllerTest extends IntegrationTest {

    @Test
    void semChaveDa401() {
        Resposta r = executar(MockMvcRequestBuilders.post("/interno/verificar"));

        assertThat(r.status()).isEqualTo(401);
    }

    @Test
    void chaveErradaDa401() {
        Resposta r = executar(MockMvcRequestBuilders.post("/interno/verificar").header("X-Ward-Chave", "chute"));

        assertThat(r.status()).isEqualTo(401);
    }

    @Test
    void chaveCertaExecutaSemLoginNemCsrf() {
        Resposta r = executar(MockMvcRequestBuilders.post("/interno/verificar").header("X-Ward-Chave", CHAVE_INTERNA))
                .esperar(200);

        assertThat(r.str("$.executado")).isEqualTo("true");
    }

    @Test
    void getNaoExecuta() {
        Resposta r = executar(MockMvcRequestBuilders.get("/interno/verificar").header("X-Ward-Chave", CHAVE_INTERNA));

        assertThat(r.status()).isIn(404, 405);
    }
}
