package com.leonycosta.ward.verificacao;

import com.leonycosta.ward.alerta.TipoAlerta;

import java.time.Duration;
import java.util.Optional;

// O que fazer depois de uma verificação: o estado novo, se avisa (CAIU ou VOLTOU), se grava um evento
// no banco (só nas mudanças) e, no VOLTOU, quanto tempo a parte ficou fora.
public record Decisao(EstadoParte novo, Optional<TipoAlerta> alerta, Optional<StatusParte> gravar, Duration foraPor) {
}
