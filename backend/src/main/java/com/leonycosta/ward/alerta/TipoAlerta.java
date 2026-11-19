package com.leonycosta.ward.alerta;

public enum TipoAlerta {
    // a parte falhou 2 vezes seguidas
    CAIU,
    // a parte respondeu de novo depois de uma queda avisada
    VOLTOU,
    // botão "Enviar teste" da tela de notificações
    TESTE
}
