package com.leonycosta.ward.verificacao;

import java.time.Instant;

// O resultado de uma verificação. codigoHttp é null quando nem houve resposta (tempo esgotado, host inexistente...);
// erro explica o motivo quando a parte está fora sem um código claro.
public record ResultadoVerificacao(boolean noAr, Integer codigoHttp, String erro, long latenciaMs, Instant em) {
}
