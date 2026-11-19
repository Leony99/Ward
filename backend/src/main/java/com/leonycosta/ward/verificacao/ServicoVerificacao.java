package com.leonycosta.ward.verificacao;

import com.leonycosta.ward.alerta.ServicoAlerta;
import com.leonycosta.ward.alerta.TipoAlerta;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

// Um ciclo de verificação (chamado a cada minuto pelo Cloud Scheduler, ou pelo @Scheduled no perfil local):
//
//   1. pega as partes com endereço (CachePartes, sem ir ao banco a cada minuto);
//   2. para uma parte que ainda não está na memória (o Ward acabou de ligar), lê o último evento dela no banco,
//      para saber se uma queda já tinha sido avisada;
//   3. verifica todas ao mesmo tempo, cada uma numa virtual thread (uma parte lenta não atrasa as outras);
//   4. aplica a RegraDeAlerta, guarda o estado novo em memória, grava no banco SÓ as mudanças e avisa os canais.
//
// Se um ciclo ainda está rodando quando outro é pedido, o segundo é ignorado (devolve false).
@Service
public class ServicoVerificacao {

    private static final Logger log = LoggerFactory.getLogger(ServicoVerificacao.class);

    private final CachePartes cache;
    private final EstadoAtual estado;
    private final Verificador verificador;
    private final RegraDeAlerta regra;
    private final EventoStatusRepository eventos;
    private final ServicoAlerta alertas;
    private final Clock relogio;
    private final AtomicBoolean rodando = new AtomicBoolean(false);
    // teto de cada verificação: o VerificadorHttp já para em 10 s; isto protege contra um verificador travado
    private final Duration tetoPorParte;

    public ServicoVerificacao(CachePartes cache, EstadoAtual estado, Verificador verificador, RegraDeAlerta regra,
                              EventoStatusRepository eventos, ServicoAlerta alertas, Clock relogio,
                              @Value("${ward.verificacao.teto-por-parte:20s}") Duration tetoPorParte) {
        this.tetoPorParte = tetoPorParte;
        this.cache = cache;
        this.estado = estado;
        this.verificador = verificador;
        this.regra = regra;
        this.eventos = eventos;
        this.alertas = alertas;
        this.relogio = relogio;
    }

    public boolean verificarTudo() {
        if (!rodando.compareAndSet(false, true)) {
            return false;
        }
        try {
            long geracao = estado.geracao();
            List<ParteVigiada> partes = cache.partes();
            List<ResultadoVerificacao> resultados = verificarEmParalelo(partes);

            List<EventoStatus> novosEventos = new ArrayList<>();
            List<Runnable> avisos = new ArrayList<>();
            for (int i = 0; i < partes.size(); i++) {
                ParteVigiada parte = partes.get(i);
                // removida ou com endereço novo durante o ciclo: este resultado não vale mais
                if (estado.esquecidaDesde(parte.parteId(), geracao)) {
                    continue;
                }
                ResultadoVerificacao r = resultados.get(i);
                EstadoParte atual = estado.de(parte.parteId()).orElse(null);
                if (atual == null) {
                    try {
                        atual = carregar(parte);
                    } catch (RuntimeException e) {
                        // sem saber se a queda já tinha sido avisada, melhor não decidir nada agora: a parte fica
                        // de fora deste ciclo e é carregada de novo no próximo (as outras seguem normalmente)
                        log.warn("Não foi possível carregar o histórico da parte {}: {}", parte.parteId(), e.getMessage());
                        continue;
                    }
                }
                Decisao d = regra.decidir(atual, r);
                // checagem e gravação juntas: se a parte foi esquecida agora há pouco, a decisão é descartada
                if (!estado.guardarSeNaoEsquecida(parte.parteId(), d.novo(), geracao)) {
                    continue;
                }

                d.gravar().ifPresent(status -> novosEventos.add(new EventoStatus(parte.parteId(), parte.url(), status,
                        status == StatusParte.FORA ? d.novo().caiuEm() : r.em(), r.codigoHttp(), r.erro(),
                        r.latenciaMs())));
                d.alerta().ifPresent(tipo -> avisos.add(() -> alertas.enviar(parte, tipo, r.codigoHttp(), r.erro(),
                        r.em(), tipo == TipoAlerta.VOLTOU ? d.foraPor() : null)));
            }
            gravar(novosEventos);
            // os avisos saem mesmo se a gravação falhou: a memória já registrou a queda como avisada,
            // então pular o aviso agora seria nunca avisar. Um aviso que falha não impede os outros.
            avisos.forEach(ServicoVerificacao::avisar);
            estado.marcarVerificacao(relogio.instant());
            estado.limparEsquecidasAte(geracao);
            return true;
        } finally {
            rodando.set(false);
        }
    }

    private static void avisar(Runnable aviso) {
        try {
            aviso.run();
        } catch (RuntimeException e) {
            log.warn("Um alerta não foi enviado: {}", e.getMessage());
        }
    }

    // O histórico é secundário: se o banco estiver fora, o ciclo segue (o status continua certo na memória)
    private void gravar(List<EventoStatus> novosEventos) {
        if (novosEventos.isEmpty()) {
            return;
        }
        try {
            eventos.saveAll(novosEventos);
        } catch (RuntimeException e) {
            log.warn("Não foi possível gravar {} evento(s) de status: {}", novosEventos.size(), e.getMessage());
        }
    }

    // Primeira vez que a parte aparece desde que o Ward ligou: o último evento do endereço atual diz se ela
    // estava fora (com a queda já avisada) e se já tem histórico
    private EstadoParte carregar(ParteVigiada parte) {
        return eventos.findFirstByParteIdAndUrlOrderByOcorridoEmDesc(parte.parteId(), parte.url())
                .map(e -> EstadoParte.inicial(e.getStatus() == StatusParte.FORA, e.getOcorridoEm(), true))
                .orElseGet(() -> EstadoParte.inicial(false, null, false));
    }

    private List<ResultadoVerificacao> verificarEmParalelo(List<ParteVigiada> partes) {
        List<Callable<ResultadoVerificacao>> tarefas = partes.stream()
                .<Callable<ResultadoVerificacao>>map(p -> () -> verificarUma(p))
                .toList();
        List<ResultadoVerificacao> resultados = new ArrayList<>(partes.size());
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<ResultadoVerificacao>> futuros =
                    executor.invokeAll(tarefas, tetoPorParte.toMillis(), TimeUnit.MILLISECONDS);
            for (Future<ResultadoVerificacao> futuro : futuros) {
                resultados.add(resultado(futuro));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Ciclo de verificação interrompido", e);
        }
        return resultados;
    }

    // Uma verificação, com o próprio tempo medido: se o verificador quebrar (um bug, não a parte fora do ar),
    // o resultado é "fora" com o tempo que de fato levou
    private ResultadoVerificacao verificarUma(ParteVigiada parte) {
        Instant em = relogio.instant();
        long inicio = System.nanoTime();
        try {
            return verificador.verificar(parte.url());
        } catch (RuntimeException e) {
            log.warn("Verificação de {} falhou de forma inesperada: {}", parte.parteId(), e.toString());
            return new ResultadoVerificacao(false, null, "erro na verificação",
                    Duration.ofNanos(System.nanoTime() - inicio).toMillis(), em);
        }
    }

    // Cancelada = ficou esperando até o teto (o invokeAll cancela quem passa dele)
    private ResultadoVerificacao resultado(Future<ResultadoVerificacao> futuro) {
        Instant agora = relogio.instant();
        try {
            return futuro.get();
        } catch (CancellationException e) {
            return new ResultadoVerificacao(false, null, "tempo esgotado", tetoPorParte.toMillis(), agora);
        } catch (ExecutionException e) {
            log.warn("Verificação falhou de forma inesperada: {}", e.getCause().toString());
            return new ResultadoVerificacao(false, null, "erro na verificação", 0, agora);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new ResultadoVerificacao(false, null, "verificação interrompida", 0, agora);
        }
    }
}
