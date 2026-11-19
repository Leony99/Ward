package com.leonycosta.ward.verificacao;

import java.time.Instant;

// O estado atual de uma parte, guardado em memória (EstadoAtual) entre um ciclo de verificação e o próximo.
//
//   status, codigoHttp, erro, latenciaMs, verificadoEm: o que o painel mostra
//   falhasSeguidas: quantas verificações seguidas falharam (2 = fora)
//   quedaAlertada:  já foi avisado que caiu (e ainda não voltou)
//   caiuEm:         quando a queda começou (a primeira falha); serve para dizer quanto tempo ficou fora
//   temEvento:      já existe algum evento desta parte no banco
public record EstadoParte(StatusParte status, Integer codigoHttp, String erro, Long latenciaMs, Instant verificadoEm,
                          int falhasSeguidas, boolean quedaAlertada, Instant caiuEm, boolean temEvento) {

    // Antes da primeira verificação desde que o Ward ligou. Os três valores vêm do último evento gravado:
    // se ele era FORA, a queda já tinha sido avisada e não deve ser avisada de novo.
    public static EstadoParte inicial(boolean quedaAlertada, Instant caiuEm, boolean temEvento) {
        return new EstadoParte(StatusParte.VERIFICANDO, null, null, null, null, 0, quedaAlertada, caiuEm, temEvento);
    }
}
