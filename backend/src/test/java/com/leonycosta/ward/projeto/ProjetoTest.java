package com.leonycosta.ward.projeto;

import com.leonycosta.ward.support.IntegrationTest;
import com.leonycosta.ward.support.Resposta;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// Projetos e as partes de cada um: criar, listar, editar e excluir, sempre só os do próprio usuário.
// As URLs dos testes usam IPs públicos escritos direto, para a proteção SSRF não precisar consultar DNS.
class ProjetoTest extends IntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    private static Map<String, Object> parte(String nome, String provedor, String url) {
        return corpo("nome", nome, "provedorRotulo", provedor, "url", url);
    }

    private static Map<String, Object> parteComId(String id, String nome, String url) {
        return corpo("id", id, "nome", nome, "provedorRotulo", null, "url", url);
    }

    private static Map<String, Object> projeto(String nome, List<Map<String, Object>> partes) {
        return corpo("nome", nome, "descricao", "Loja de roupas", "partes", partes);
    }

    private Resposta criar(UUID usuario, String nome, List<Map<String, Object>> partes) {
        return post("/api/projetos", projeto(nome, partes), comoUsuario(usuario));
    }

    private static List<Map<String, Object>> tresPartes() {
        return List.of(
                parte("Site", "Cloudflare Workers", "https://8.8.8.8/"),
                parte("Pack API", "Google Cloud Run", "https://8.8.4.4/actuator/health/liveness"),
                parte("PostgreSQL", "Neon", null));
    }

    @Test
    void criaProjetoComPartesNaOrdem() {
        UUID usuario = novoUsuario();

        Resposta r = criar(usuario, "Pack", tresPartes()).esperar(201);

        assertThat(r.str("$.id")).isNotBlank();
        assertThat(r.str("$.nome")).isEqualTo("Pack");
        assertThat(r.str("$.descricao")).isEqualTo("Loja de roupas");
        assertThat(r.lista("$.partes[*].nome")).containsExactly("Site", "Pack API", "PostgreSQL");
        assertThat(r.lista("$.partes[*].posicao")).containsExactly("0", "1", "2");
        assertThat(r.str("$.partes[1].provedorRotulo")).isEqualTo("Google Cloud Run");
    }

    @Test
    void listaSoProjetosDoUsuario() {
        UUID dono = novoUsuario();
        UUID outro = novoUsuario();
        criar(dono, "Do dono", tresPartes()).esperar(201);
        criar(outro, "Do outro", tresPartes()).esperar(201);

        Resposta r = get("/api/projetos", comoUsuario(dono)).esperar(200);

        assertThat(r.lista("$.projetos[*].nome")).containsExactly("Do dono");
        assertThat(r.lista("$.projetos[0].partes[*].nome")).containsExactly("Site", "Pack API", "PostgreSQL");
    }

    @Test
    void projetoDeOutroUsuarioDa404NoPutENoDelete() {
        UUID dono = novoUsuario();
        UUID intruso = novoUsuario();
        String id = criar(dono, "Privado", tresPartes()).esperar(201).str("$.id");

        put("/api/projetos/" + id, projeto("Invadido", tresPartes()), comoUsuario(intruso)).esperar(404);
        delete("/api/projetos/" + id, comoUsuario(intruso)).esperar(404);

        assertThat(get("/api/projetos", comoUsuario(dono)).lista("$.projetos[*].nome")).containsExactly("Privado");
    }

    @Test
    void projetoInexistenteDa404() {
        put("/api/projetos/" + UUID.randomUUID(), projeto("X", tresPartes()), comoUsuario(novoUsuario())).esperar(404);
    }

    @Test
    void statusInicialDependeDeTerEndereco() {
        Resposta r = criar(novoUsuario(), "Pack", tresPartes()).esperar(201);

        assertThat(r.lista("$.partes[*].status")).containsExactly("VERIFICANDO", "VERIFICANDO", "SEM_VERIFICACAO");
    }

    @Test
    void urlVaziaViraSemVerificacao() {
        Resposta r = criar(novoUsuario(), "Pack", List.of(parte("Banco", "Neon", "   "))).esperar(201);

        assertThat(r.str("$.partes[0].url")).isNull();
        assertThat(r.str("$.partes[0].status")).isEqualTo("SEM_VERIFICACAO");
    }

    @Test
    void editarMantemIdDasPartesQueContinuamERemoveAsQueSairam() {
        UUID usuario = novoUsuario();
        Resposta criado = criar(usuario, "Pack", tresPartes()).esperar(201);
        String projetoId = criado.str("$.id");
        String idSite = criado.str("$.partes[0].id");
        String idApi = criado.str("$.partes[1].id");
        String idBanco = criado.str("$.partes[2].id");

        // a API sobe para o topo, o site muda de nome, o banco sai e entra uma parte nova
        Resposta r = put("/api/projetos/" + projetoId, projeto("Pack 2", List.of(
                parteComId(idApi, "Pack API", "https://8.8.4.4/actuator/health/liveness"),
                parteComId(idSite, "Loja", "https://8.8.8.8/"),
                parte("Fila", "Cloud Tasks", null))), comoUsuario(usuario)).esperar(200);

        assertThat(r.str("$.nome")).isEqualTo("Pack 2");
        assertThat(r.lista("$.partes[*].id")).startsWith(idApi, idSite).doesNotContain(idBanco).hasSize(3);
        assertThat(r.lista("$.partes[*].nome")).containsExactly("Pack API", "Loja", "Fila");
        assertThat(jdbc.queryForObject("select count(*) from parte where id = ?::uuid", Integer.class, idBanco)).isZero();
    }

    @Test
    void parteDeOutroProjetoNoPutDa400() {
        UUID usuario = novoUsuario();
        String idDeOutroProjeto = criar(usuario, "A", tresPartes()).esperar(201).str("$.partes[0].id");
        String projetoB = criar(usuario, "B", tresPartes()).esperar(201).str("$.id");

        put("/api/projetos/" + projetoB, projeto("B", List.of(parteComId(idDeOutroProjeto, "Roubada", null))),
                comoUsuario(usuario)).esperar(400);
    }

    @Test
    void onzePartesDa400() {
        List<Map<String, Object>> partes = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            partes.add(parte("Parte " + i, null, null));
        }

        Resposta r = criar(novoUsuario(), "Grande", partes).esperar(400);

        assertThat(r.str("$.detail")).contains("10");
    }

    @Test
    void dezPartesPassa() {
        List<Map<String, Object>> partes = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            partes.add(parte("Parte " + i, null, null));
        }

        criar(novoUsuario(), "No limite", partes).esperar(201);
    }

    @Test
    void urlBloqueadaDa400ECitaAParte() {
        Resposta r = criar(novoUsuario(), "SSRF",
                List.of(parte("Metadados", null, "http://169.254.169.254/computeMetadata/v1/"))).esperar(400);

        assertThat(r.str("$.detail")).contains("Metadados");
    }

    @Test
    void urlSemEsquemaDa400() {
        criar(novoUsuario(), "Sem esquema", List.of(parte("Site", null, "pack.com.br"))).esperar(400);
    }

    @Test
    void nomeVazioDa400() {
        criar(novoUsuario(), " ", tresPartes()).esperar(400);
        criar(novoUsuario(), "Ok", List.of(parte("", null, null))).esperar(400);
    }

    @Test
    void excluirApagaPartesEmCascata() {
        UUID usuario = novoUsuario();
        Resposta criado = criar(usuario, "Temporário", tresPartes()).esperar(201);

        delete("/api/projetos/" + criado.str("$.id"), comoUsuario(usuario)).esperar(204);

        assertThat(get("/api/projetos", comoUsuario(usuario)).tamanho("$.projetos")).isZero();
        assertThat(jdbc.queryForObject("select count(*) from parte where id = ?::uuid", Integer.class,
                criado.str("$.partes[0].id"))).isZero();
    }

    @Test
    void semLimiteDeProjetos() {
        UUID usuario = novoUsuario();
        for (int i = 0; i < 25; i++) {
            criar(usuario, "Projeto " + i, List.of(parte("Site", null, null))).esperar(201);
        }

        assertThat(get("/api/projetos", comoUsuario(usuario)).tamanho("$.projetos")).isEqualTo(25);
    }

    @Test
    void semLoginDa401() {
        get("/api/projetos", null).esperar(401);
    }
}
