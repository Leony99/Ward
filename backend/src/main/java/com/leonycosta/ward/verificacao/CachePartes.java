package com.leonycosta.ward.verificacao;

import com.leonycosta.ward.projeto.ParteRepository;
import com.leonycosta.ward.projeto.ProjetoAlterado;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// A lista de partes vigiadas, guardada em memória para o ciclo não consultar o banco a cada minuto.
//
// É recarregada quando um projeto muda (evento ProjetoAlterado, depois que a mudança foi gravada) e, por segurança,
// a cada 6 h. Como o Ward roda com uma instância só, toda mudança passa por aqui; uma recarga frequente
// (ex.: a cada 10 min) manteria o Neon acordado o tempo todo, porque ele só dorme depois de 5 min sem uso.
@Component
public class CachePartes {

    static final Duration RECARGA = Duration.ofHours(6);

    private final ParteRepository partes;
    private final EstadoAtual estado;
    private final Clock relogio;

    private volatile List<ParteVigiada> lista = List.of();
    private volatile Instant carregadaEm;
    private volatile boolean invalida = true;

    public CachePartes(ParteRepository partes, EstadoAtual estado, Clock relogio) {
        this.partes = partes;
        this.estado = estado;
        this.relogio = relogio;
    }

    public List<ParteVigiada> partes() {
        Instant agora = relogio.instant();
        if (invalida || carregadaEm == null || carregadaEm.plus(RECARGA).isBefore(agora)) {
            // marca antes de consultar: uma mudança que chegue durante a consulta invalida de novo
            invalida = false;
            lista = List.copyOf(partes.partesVigiadas());
            carregadaEm = agora;
        }
        return lista;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void projetoAlterado(ProjetoAlterado evento) {
        invalida = true;
        Set<UUID> esquecer = new HashSet<>(evento.partesRemovidas());
        esquecer.addAll(evento.partesComUrlNova());
        estado.esquecer(esquecer);
    }
}
