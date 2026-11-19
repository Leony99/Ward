package com.leonycosta.ward.verificacao;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

// O status que o painel mostra para uma parte, lido da memória (EstadoAtual), sem ir ao banco.
@Component
public class ConsultaStatus {

    public record ParteStatus(StatusParte status, Integer codigoHttp, Long latenciaMs, String erro,
                              Instant verificadoEm) {
    }

    private final EstadoAtual estado;

    public ConsultaStatus(EstadoAtual estado) {
        this.estado = estado;
    }

    public ParteStatus de(UUID parteId, String url) {
        if (url == null) {
            return new ParteStatus(StatusParte.SEM_VERIFICACAO, null, null, null, null);
        }
        return estado.de(parteId)
                .map(e -> new ParteStatus(e.status(), e.codigoHttp(), e.latenciaMs(), e.erro(), e.verificadoEm()))
                .orElseGet(() -> new ParteStatus(StatusParte.VERIFICANDO, null, null, null, null));
    }

    public Instant ultimaVerificacao() {
        return estado.ultimaVerificacao();
    }
}
