package com.leonycosta.ward.alerta;

import com.leonycosta.ward.support.IntegrationTest;
import com.leonycosta.ward.support.Resposta;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// Por onde cada projeto avisa: e-mail e Discord funcionam; o WhatsApp aparece, mas não pode ser ligado.
class CanaisTest extends IntegrationTest {

    private static final String WEBHOOK = "https://discord.com/api/webhooks/123456789/abcDEF-xyz_9";

    @Autowired
    JdbcTemplate jdbc;

    private String novoProjeto(UUID usuario) {
        return post("/api/projetos", corpo("nome", "Pack", "descricao", null,
                "partes", List.of(corpo("nome", "Site", "provedorRotulo", null, "url", null))), comoUsuario(usuario))
                .esperar(201).str("$.id");
    }

    private static Map<String, Object> canal(String tipo, boolean ativo, String destino) {
        return corpo("tipo", tipo, "ativo", ativo, "destino", destino);
    }

    private Resposta salvar(UUID usuario, String projeto, List<Map<String, Object>> canais) {
        return put("/api/projetos/" + projeto + "/alertas", canais, comoUsuario(usuario));
    }

    private String emailDo(UUID usuario) {
        return get("/api/eu", comoUsuario(usuario)).esperar(200).str("$.email");
    }

    @Test
    void semConfiguracaoDevolveOsTresComEmailDaConta() {
        UUID usuario = novoUsuario();
        String projeto = novoProjeto(usuario);

        Resposta r = get("/api/projetos/" + projeto + "/alertas", comoUsuario(usuario)).esperar(200);

        assertThat(r.lista("$[*].tipo")).containsExactly("EMAIL", "DISCORD", "WHATSAPP");
        assertThat(r.lista("$[*].ativo")).containsOnly("false");
        assertThat(r.str("$[0].destinoMascarado")).isEqualTo(emailDo(usuario));
        assertThat(r.str("$[1].destinoMascarado")).isNull();
        assertThat(r.lista("$[*].disponivel")).containsExactly("true", "true", "false");
    }

    @Test
    void ligaEmailEDiscord() {
        UUID usuario = novoUsuario();
        String projeto = novoProjeto(usuario);

        Resposta r = salvar(usuario, projeto, List.of(
                canal("EMAIL", true, "alertas@teste.com"),
                canal("DISCORD", true, WEBHOOK))).esperar(200);

        assertThat(r.lista("$[*].ativo")).containsExactly("true", "true", "false");
        assertThat(r.str("$[0].destinoMascarado")).isEqualTo("alertas@teste.com");
    }

    @Test
    void whatsappAtivoDa400() {
        UUID usuario = novoUsuario();
        String projeto = novoProjeto(usuario);

        salvar(usuario, projeto, List.of(canal("WHATSAPP", true, "+5521999990000"))).esperar(400);
    }

    @Test
    void discordComUrlQueNaoEDoDiscordDa400() {
        UUID usuario = novoUsuario();
        String projeto = novoProjeto(usuario);

        salvar(usuario, projeto, List.of(canal("DISCORD", true, "https://exemplo.com/api/webhooks/1/abc"))).esperar(400);
        salvar(usuario, projeto, List.of(canal("DISCORD", true, "http://discord.com/api/webhooks/1/abc"))).esperar(400);
    }

    @Test
    void aceitaWebhooksDasVersoesDeTesteDoDiscordEDeTopicos() {
        UUID usuario = novoUsuario();
        String projeto = novoProjeto(usuario);

        // Discord PTB e Canary (versões de teste do app) e webhook que posta num tópico (thread) do canal
        salvar(usuario, projeto, List.of(canal("DISCORD", true, "https://ptb.discord.com/api/webhooks/1/abc"))).esperar(200);
        salvar(usuario, projeto, List.of(canal("DISCORD", true, "https://canary.discord.com/api/webhooks/1/abc"))).esperar(200);
        salvar(usuario, projeto, List.of(canal("DISCORD", true, "https://discord.com/api/webhooks/1/abc?thread_id=123"))).esperar(200);
    }

    @Test
    void recusaSubdominioOuParametroQueNaoSaoDoDiscord() {
        UUID usuario = novoUsuario();
        String projeto = novoProjeto(usuario);

        salvar(usuario, projeto, List.of(canal("DISCORD", true, "https://evil.discord.com/api/webhooks/1/abc"))).esperar(400);
        salvar(usuario, projeto, List.of(canal("DISCORD", true, "https://discord.com/api/webhooks/1/abc?redirect=x"))).esperar(400);
    }

    @Test
    void discordAtivoSemWebhookDa400() {
        UUID usuario = novoUsuario();
        String projeto = novoProjeto(usuario);

        salvar(usuario, projeto, List.of(canal("DISCORD", true, null))).esperar(400);
    }

    @Test
    void emailInvalidoDa400() {
        UUID usuario = novoUsuario();
        String projeto = novoProjeto(usuario);

        salvar(usuario, projeto, List.of(canal("EMAIL", true, "não-é-email"))).esperar(400);
    }

    @Test
    void discordSalvoVoltaMascaradoECifradoNoBanco() {
        UUID usuario = novoUsuario();
        String projeto = novoProjeto(usuario);

        Resposta r = salvar(usuario, projeto, List.of(canal("DISCORD", true, WEBHOOK))).esperar(200);

        assertThat(r.str("$[1].destinoMascarado")).isEqualTo("…/" + WEBHOOK.substring(WEBHOOK.length() - 6));
        assertThat(r.corpo()).doesNotContain("abcDEF");
        byte[] noBanco = jdbc.queryForObject(
                "select destino_cifrado from canal_alerta where projeto_id = ?::uuid and tipo = 'DISCORD'",
                byte[].class, projeto);
        assertThat(new String(noBanco, StandardCharsets.ISO_8859_1)).doesNotContain("discord").doesNotContain("abcDEF");
    }

    @Test
    void destinoNuloMantemOAnterior() {
        UUID usuario = novoUsuario();
        String projeto = novoProjeto(usuario);
        salvar(usuario, projeto, List.of(canal("DISCORD", true, WEBHOOK))).esperar(200);

        // a tela não conhece o webhook salvo: desligar e religar manda destino nulo
        salvar(usuario, projeto, List.of(canal("DISCORD", false, null))).esperar(200);
        Resposta r = salvar(usuario, projeto, List.of(canal("DISCORD", true, null))).esperar(200);

        assertThat(r.str("$[1].ativo")).isEqualTo("true");
        assertThat(r.str("$[1].destinoMascarado")).isEqualTo("…/" + WEBHOOK.substring(WEBHOOK.length() - 6));
    }

    @Test
    void emailVazioVoltaParaOEmailDaConta() {
        UUID usuario = novoUsuario();
        String projeto = novoProjeto(usuario);
        salvar(usuario, projeto, List.of(canal("EMAIL", true, "outro@teste.com"))).esperar(200);

        Resposta r = salvar(usuario, projeto, List.of(canal("EMAIL", true, ""))).esperar(200);

        assertThat(r.str("$[0].destinoMascarado")).isEqualTo(emailDo(usuario));
    }

    @Test
    void canaisDeOutroUsuarioDa404() {
        String projeto = novoProjeto(novoUsuario());
        UUID intruso = novoUsuario();

        get("/api/projetos/" + projeto + "/alertas", comoUsuario(intruso)).esperar(404);
        salvar(intruso, projeto, List.of(canal("EMAIL", true, null))).esperar(404);
        post("/api/projetos/" + projeto + "/alertas/EMAIL/teste", null, comoUsuario(intruso)).esperar(404);
    }

    @Test
    void testeDeCanalInativoDa400() {
        UUID usuario = novoUsuario();
        String projeto = novoProjeto(usuario);

        Resposta r = post("/api/projetos/" + projeto + "/alertas/DISCORD/teste", null, comoUsuario(usuario)).esperar(400);

        assertThat(r.str("$.detail")).isNotBlank();
    }

    @Test
    void excluirProjetoApagaOsCanais() {
        UUID usuario = novoUsuario();
        String projeto = novoProjeto(usuario);
        salvar(usuario, projeto, List.of(canal("EMAIL", true, null))).esperar(200);

        delete("/api/projetos/" + projeto, comoUsuario(usuario)).esperar(204);

        assertThat(jdbc.queryForObject("select count(*) from canal_alerta where projeto_id = ?::uuid",
                Integer.class, projeto)).isZero();
    }
}
