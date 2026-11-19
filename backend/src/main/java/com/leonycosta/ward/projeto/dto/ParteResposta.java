package com.leonycosta.ward.projeto.dto;

import com.leonycosta.ward.verificacao.StatusParte;

import java.time.Instant;
import java.util.UUID;

// Uma parte no painel, com o status atual. codigoHttp, latenciaMs, erro e verificadoEm vêm da última verificação.
public record ParteResposta(UUID id, String nome, String provedorRotulo, String url, int posicao,
                            StatusParte status, Integer codigoHttp, Long latenciaMs, String erro,
                            Instant verificadoEm) {
}
