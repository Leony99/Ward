package com.leonycosta.ward.verificacao;

import com.leonycosta.ward.alerta.CanalAlertaRepository;
import com.leonycosta.ward.alerta.FalhaNoEnvio;
import com.leonycosta.ward.alerta.MensagemAlerta;
import com.leonycosta.ward.alerta.NotificadorDiscord;
import com.leonycosta.ward.alerta.NotificadorEmail;
import com.leonycosta.ward.alerta.TipoAlerta;
import com.leonycosta.ward.alerta.TipoCanal;
import com.leonycosta.ward.support.IntegrationTest;
import com.leonycosta.ward.support.Resposta;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// O ciclo de verificação inteiro: verifica as partes, decide pela regra, grava só as mudanças e avisa os canais.
// O verificador HTTP e os notificadores são trocados por dublês: os testes dizem o que cada endereço responde
// e conferem quem recebeu aviso.
class ServicoVerificacaoTest extends IntegrationTest {

    private static final String WEBHOOK = "https://discord.com/api/webhooks/1/teste";

    @MockitoBean
    Verificador verificador;

    @MockitoBean
    NotificadorDiscord discord;

    @MockitoBean
    NotificadorEmail email;

    // o repositório de verdade, mas que um teste pode fazer falhar (banco fora do ar)
    @MockitoSpyBean
    EventoStatusRepository eventosNoBanco;

    @MockitoSpyBean
    CanalAlertaRepository canaisNoBanco;

    @Autowired
    ServicoVerificacao servico;

    @Autowired
    EstadoAtual estado;

    @Autowired
    JdbcTemplate jdbc;

    // o que cada endereço responde; quem não está aqui responde 200
    private final Map<String, Supplier<ResultadoVerificacao>> respostas = new ConcurrentHashMap<>();

    @BeforeEach
    void preparar() {
        when(discord.tipo()).thenReturn(TipoCanal.DISCORD);
        when(email.tipo()).thenReturn(TipoCanal.EMAIL);
        when(verificador.verificar(anyString())).thenAnswer(inv -> {
            String url = inv.getArgument(0);
            return respostas.getOrDefault(url, () -> ok()).get();
        });
    }

    private static ResultadoVerificacao ok() {
        return new ResultadoVerificacao(true, 200, null, 50, Instant.now());
    }

    private static ResultadoVerificacao falha() {
        return new ResultadoVerificacao(false, 503, null, 90, Instant.now());
    }

    private void responder(String url, Supplier<ResultadoVerificacao> resposta) {
        respostas.put(url, resposta);
    }

    // ------------------------------------------------------------------ cenário

    private record Cenario(UUID usuario, String projetoId, String nome, String parteId, String url) {
    }

    // Projeto com uma parte vigiada e o Discord ligado
    private Cenario projetoComDiscord() {
        UUID usuario = novoUsuario();
        String nome = "Projeto " + unico();
        String url = "https://8.8.8.8/" + unico();
        Resposta r = post("/api/projetos", corpo("nome", nome, "descricao", null, "partes",
                List.of(corpo("nome", "API", "provedorRotulo", null, "url", url))), comoUsuario(usuario)).esperar(201);
        String projetoId = r.str("$.id");
        put("/api/projetos/" + projetoId + "/alertas",
                List.of(corpo("tipo", "DISCORD", "ativo", true, "destino", WEBHOOK)), comoUsuario(usuario)).esperar(200);
        return new Cenario(usuario, projetoId, nome, r.str("$.partes[0].id"), url);
    }

    private void ciclo() {
        assertThat(servico.verificarTudo()).isTrue();
    }

    // mensagens que o Discord recebeu sobre este projeto
    private List<MensagemAlerta> discordRecebeu(String projeto) {
        return mensagens(discord, projeto);
    }

    private static List<MensagemAlerta> mensagens(Object notificador, String projeto) {
        return mockingDetails(notificador).getInvocations().stream()
                .filter(i -> i.getMethod().getName().equals("enviar"))
                .map(i -> (MensagemAlerta) i.getArgument(1))
                .filter(m -> m.projeto().equals(projeto))
                .toList();
    }

    private int eventos(String parteId, String status) {
        return jdbc.queryForObject("select count(*) from evento_status where parte_id = ?::uuid and status = ?",
                Integer.class, parteId, status);
    }

    private int eventos(String parteId) {
        return jdbc.queryForObject("select count(*) from evento_status where parte_id = ?::uuid", Integer.class, parteId);
    }

    // ------------------------------------------------------------------ testes

    @Test
    void duasFalhasGravamUmEventoForaEEnviamUmAlerta() {
        Cenario c = projetoComDiscord();
        ciclo();
        responder(c.url(), ServicoVerificacaoTest::falha);

        ciclo();
        assertThat(discordRecebeu(c.nome())).isEmpty();
        ciclo();

        assertThat(eventos(c.parteId(), "FORA")).isEqualTo(1);
        List<MensagemAlerta> recebidas = discordRecebeu(c.nome());
        assertThat(recebidas).hasSize(1);
        assertThat(recebidas.getFirst().tipo()).isEqualTo(TipoAlerta.CAIU);
        assertThat(recebidas.getFirst().parte()).isEqualTo("API");
        assertThat(recebidas.getFirst().codigoHttp()).isEqualTo(503);
        verify(discord, atLeast(1)).enviar(eq(WEBHOOK), any());
    }

    @Test
    void terceiraFalhaNaoGravaNemAlerta() {
        Cenario c = projetoComDiscord();
        responder(c.url(), ServicoVerificacaoTest::falha);

        ciclo();
        ciclo();
        ciclo();

        assertThat(eventos(c.parteId(), "FORA")).isEqualTo(1);
        assertThat(discordRecebeu(c.nome())).hasSize(1);
    }

    @Test
    void semMudancaNaoTocaOBanco() {
        Cenario c = projetoComDiscord();
        ciclo();
        int depoisDoPrimeiro = eventos(c.parteId());

        ciclo();
        ciclo();
        ciclo();

        assertThat(depoisDoPrimeiro).isEqualTo(1);
        assertThat(eventos(c.parteId())).isEqualTo(1);
    }

    @Test
    void parteSemUrlNaoEVerificada() {
        UUID usuario = novoUsuario();
        post("/api/projetos", corpo("nome", "Sem url", "descricao", null, "partes",
                List.of(corpo("nome", "Banco", "provedorRotulo", "Neon", "url", null))), comoUsuario(usuario)).esperar(201);

        ciclo();

        verify(verificador, never()).verificar(null);
        assertThat(get("/api/projetos", comoUsuario(usuario)).str("$.projetos[0].partes[0].status"))
                .isEqualTo("SEM_VERIFICACAO");
    }

    @Test
    void whatsappNuncaRecebe() {
        Cenario c = projetoComDiscord();
        // mesmo que alguém ligue o WhatsApp direto no banco, ele não tem notificador e é ignorado
        jdbc.update("insert into canal_alerta (id, projeto_id, tipo, ativo) values (?::uuid, ?::uuid, 'WHATSAPP', true)",
                UUID.randomUUID().toString(), c.projetoId());
        responder(c.url(), ServicoVerificacaoTest::falha);

        ciclo();
        ciclo();

        assertThat(discordRecebeu(c.nome())).hasSize(1);
    }

    @Test
    void notificadorQueFalhaNaoImpedeOsOutros() {
        Cenario c = projetoComDiscord();
        put("/api/projetos/" + c.projetoId() + "/alertas", List.of(corpo("tipo", "EMAIL", "ativo", true, "destino", null)),
                comoUsuario(c.usuario())).esperar(200);
        doThrow(new FalhaNoEnvio("Resend fora")).when(email).enviar(anyString(), any());
        responder(c.url(), ServicoVerificacaoTest::falha);

        ciclo();
        ciclo();

        assertThat(mensagens(email, c.nome())).hasSize(1);
        assertThat(discordRecebeu(c.nome())).hasSize(1);
    }

    @Test
    void falhaAoGravarNoBancoNaoImpedeOAlerta() {
        Cenario c = projetoComDiscord();
        responder(c.url(), ServicoVerificacaoTest::falha);
        ciclo();
        doThrow(new DataAccessResourceFailureException("banco fora"))
                .when(eventosNoBanco).saveAll(any());

        ciclo();

        assertThat(discordRecebeu(c.nome())).hasSize(1);
    }

    @Test
    void falhaAoLerOEstadoDeUmaParteNaoPerdeOAlertaDeOutra() {
        Cenario caiu = projetoComDiscord();
        responder(caiu.url(), ServicoVerificacaoTest::falha);
        ciclo();
        // uma parte nova (ainda fora da memória) cujo histórico não dá para ler: banco fora naquela hora
        Cenario nova = projetoComDiscord();
        doThrow(new DataAccessResourceFailureException("banco fora"))
                .when(eventosNoBanco).findFirstByParteIdAndUrlOrderByOcorridoEmDesc(eq(UUID.fromString(nova.parteId())), anyString());

        ciclo();

        assertThat(discordRecebeu(caiu.nome())).hasSize(1);
        // a parte que não deu para carregar fica de fora deste ciclo e é tentada de novo no próximo
        assertThat(estado.de(UUID.fromString(nova.parteId()))).isEmpty();
    }

    @Test
    void falhaAoBuscarOsCanaisDeUmProjetoNaoPerdeOAlertaDeOutro() {
        Cenario a = projetoComDiscord();
        Cenario b = projetoComDiscord();
        responder(a.url(), ServicoVerificacaoTest::falha);
        responder(b.url(), ServicoVerificacaoTest::falha);
        ciclo();
        doThrow(new DataAccessResourceFailureException("banco fora"))
                .when(canaisNoBanco).findAllByProjetoId(UUID.fromString(a.projetoId()));

        ciclo();

        assertThat(discordRecebeu(b.nome())).hasSize(1);
        assertThat(estado.ultimaVerificacao()).isNotNull();
    }

    @Test
    void reinicioComQuedaAbertaNaoRepeteCaiuEAlertaVoltou() {
        Cenario c = projetoComDiscord();
        // queda avisada 30 min atrás, antes de o Ward reiniciar
        jdbc.update("insert into evento_status (id, parte_id, url, status, ocorrido_em) values (?::uuid, ?::uuid, ?, 'FORA', ?)",
                UUID.randomUUID().toString(), c.parteId(), c.url(),
                Timestamp.from(Instant.now().minus(Duration.ofMinutes(30))));
        estado.esquecer(List.of(UUID.fromString(c.parteId())));
        responder(c.url(), ServicoVerificacaoTest::falha);

        ciclo();
        ciclo();
        assertThat(discordRecebeu(c.nome())).isEmpty();

        responder(c.url(), ServicoVerificacaoTest::ok);
        ciclo();

        List<MensagemAlerta> recebidas = discordRecebeu(c.nome());
        assertThat(recebidas).hasSize(1);
        assertThat(recebidas.getFirst().tipo()).isEqualTo(TipoAlerta.VOLTOU);
        assertThat(recebidas.getFirst().foraPor()).isGreaterThanOrEqualTo(Duration.ofMinutes(29));
    }

    @Test
    void trocarUrlDuranteQuedaRecomecaEstado() {
        Cenario c = projetoComDiscord();
        responder(c.url(), ServicoVerificacaoTest::falha);
        ciclo();
        ciclo();
        assertThat(discordRecebeu(c.nome())).hasSize(1);

        String urlNova = "https://8.8.4.4/" + unico();
        put("/api/projetos/" + c.projetoId(), corpo("nome", c.nome(), "descricao", null, "partes",
                List.of(corpo("id", c.parteId(), "nome", "API", "provedorRotulo", null, "url", urlNova))),
                comoUsuario(c.usuario())).esperar(200);
        ciclo();

        // o endereço novo responde bem, mas não "voltou": ele nunca tinha caído
        assertThat(discordRecebeu(c.nome())).hasSize(1);
        assertThat(estado.de(UUID.fromString(c.parteId()))).get()
                .extracting(EstadoParte::status).isEqualTo(StatusParte.NO_AR);
    }

    @Test
    void parteRemovidaNaoGeraAlertaNemFicaNoEstado() {
        Cenario c = projetoComDiscord();
        responder(c.url(), ServicoVerificacaoTest::falha);
        ciclo();
        ciclo();

        delete("/api/projetos/" + c.projetoId(), comoUsuario(c.usuario())).esperar(204);
        responder(c.url(), ServicoVerificacaoTest::ok);
        ciclo();

        assertThat(discordRecebeu(c.nome())).hasSize(1);
        assertThat(estado.de(UUID.fromString(c.parteId()))).isEmpty();
    }

    @Test
    void cicloEmAndamentoIgnoraOSegundo() throws Exception {
        Cenario c = projetoComDiscord();
        CountDownLatch comecou = new CountDownLatch(1);
        CountDownLatch liberar = new CountDownLatch(1);
        responder(c.url(), () -> {
            comecou.countDown();
            try {
                liberar.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return ok();
        });

        CompletableFuture<Boolean> primeiro = CompletableFuture.supplyAsync(servico::verificarTudo);
        try {
            assertThat(comecou.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(servico.verificarTudo()).isFalse();
        } finally {
            liberar.countDown();
        }
        assertThat(primeiro.get(10, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void parteQueDemoraNaoAtrasaAsOutras() {
        UUID usuario = novoUsuario();
        String lenta = "https://8.8.8.8/lenta-" + unico();
        List<Map<String, Object>> partes = new ArrayList<>();
        partes.add(corpo("nome", "Lenta", "provedorRotulo", null, "url", lenta));
        for (int i = 0; i < 5; i++) {
            partes.add(corpo("nome", "Rápida " + i, "provedorRotulo", null, "url", "https://8.8.4.4/r" + i + "-" + unico()));
        }
        post("/api/projetos", corpo("nome", "Muitas", "descricao", null, "partes", partes), comoUsuario(usuario)).esperar(201);
        responder(lenta, () -> {
            try {
                Thread.sleep(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return ok();
        });

        long inicio = System.nanoTime();
        ciclo();

        assertThat(Duration.ofNanos(System.nanoTime() - inicio)).isLessThan(Duration.ofSeconds(4));
        Resposta painel = get("/api/projetos", comoUsuario(usuario)).esperar(200);
        assertThat(painel.lista("$.projetos[0].partes[*].status")).containsOnly("NO_AR");
    }

    @Test
    void painelMostraStatusDaMemoria() {
        Cenario c = projetoComDiscord();
        Resposta antes = get("/api/projetos", comoUsuario(c.usuario())).esperar(200);
        assertThat(antes.str("$.projetos[0].partes[0].status")).isEqualTo("VERIFICANDO");

        ciclo();

        Resposta depois = get("/api/projetos", comoUsuario(c.usuario())).esperar(200);
        assertThat(depois.str("$.ultimaVerificacao")).isNotNull();
        assertThat(depois.str("$.projetos[0].partes[0].status")).isEqualTo("NO_AR");
        assertThat(depois.str("$.projetos[0].partes[0].codigoHttp")).isEqualTo("200");
        assertThat(depois.str("$.projetos[0].partes[0].latenciaMs")).isEqualTo("50");
        assertThat(depois.str("$.projetos[0].partes[0].verificadoEm")).isNotNull();
    }

    @Test
    void painelMostraForaComOCodigo() {
        Cenario c = projetoComDiscord();
        responder(c.url(), ServicoVerificacaoTest::falha);
        ciclo();
        ciclo();

        Resposta r = get("/api/projetos", comoUsuario(c.usuario())).esperar(200);

        assertThat(r.str("$.projetos[0].partes[0].status")).isEqualTo("FORA");
        assertThat(r.str("$.projetos[0].partes[0].codigoHttp")).isEqualTo("503");
    }
}
