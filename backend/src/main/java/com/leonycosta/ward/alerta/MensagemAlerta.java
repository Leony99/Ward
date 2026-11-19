package com.leonycosta.ward.alerta;

import java.time.Duration;
import java.time.Instant;

// O que um alerta conta. parte, url, codigoHttp, erro e foraPor podem ser nulos (ex.: no alerta de teste).
public record MensagemAlerta(TipoAlerta tipo, String projeto, String parte, String url, Integer codigoHttp,
                             String erro, Instant em, Duration foraPor) {
}
