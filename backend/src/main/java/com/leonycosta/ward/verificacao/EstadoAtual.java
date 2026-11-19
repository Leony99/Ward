package com.leonycosta.ward.verificacao;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

// O status atual de cada parte, em memória. Fica aqui (e não no banco) para o ciclo de verificação não precisar
// consultar nem gravar no banco a cada minuto: assim o Neon do Ward pode dormir. Por isso o Cloud Run do Ward
// roda com no máximo 1 instância (duas teriam memórias diferentes).
//
// Ao religar, a memória começa vazia: o ServicoVerificacao recarrega do banco só o necessário (o último evento).
@Component
public class EstadoAtual {

    private final Map<UUID, EstadoParte> estados = new ConcurrentHashMap<>();
    // cada "esquecer" ganha um número crescente; um ciclo que começou antes descarta o resultado dessas partes
    private final AtomicLong geracao = new AtomicLong();
    private final Map<UUID, Long> esquecidas = new ConcurrentHashMap<>();
    private volatile Instant ultimaVerificacao;

    public Optional<EstadoParte> de(UUID parteId) {
        return Optional.ofNullable(estados.get(parteId));
    }

    // A parte saiu do projeto ou trocou de endereço: o estado dela recomeça do zero.
    // synchronized junto com guardarSeNaoEsquecida: nunca acontecem ao mesmo tempo, então o ciclo não consegue
    // guardar o estado de uma parte no exato momento em que ela está sendo esquecida.
    public synchronized void esquecer(Collection<UUID> partes) {
        long g = geracao.incrementAndGet();
        for (UUID id : partes) {
            estados.remove(id);
            esquecidas.put(id, g);
        }
    }

    // Guarda o estado de uma parte verificada por um ciclo que começou em "geracao", só se ela não foi esquecida
    // desde então (removida ou com endereço novo). Devolve se guardou.
    public synchronized boolean guardarSeNaoEsquecida(UUID parteId, EstadoParte estado, long geracao) {
        if (esquecidaDesde(parteId, geracao)) {
            return false;
        }
        estados.put(parteId, estado);
        return true;
    }

    public long geracao() {
        return geracao.get();
    }

    // A parte foi esquecida depois do momento "geracao"? (ex.: removida no meio de um ciclo)
    public boolean esquecidaDesde(UUID parteId, long geracao) {
        return esquecidas.getOrDefault(parteId, 0L) > geracao;
    }

    // No fim de um ciclo que começou em "geracao": o que foi esquecido até ali não serve a nenhum ciclo futuro
    // (eles começam depois), então sai da memória. O que foi esquecido durante o ciclo fica para o próximo.
    void limparEsquecidasAte(long geracao) {
        esquecidas.values().removeIf(g -> g <= geracao);
    }

    int esquecidasGuardadas() {
        return esquecidas.size();
    }

    public Instant ultimaVerificacao() {
        return ultimaVerificacao;
    }

    void marcarVerificacao(Instant em) {
        this.ultimaVerificacao = em;
    }
}
