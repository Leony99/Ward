package com.leonycosta.ward.verificacao;

// O status de uma parte no painel. Só NO_AR e FORA vão para o banco (evento_status); os outros só existem na tela.
public enum StatusParte {
    // respondeu 2xx ou 3xx
    NO_AR,
    // falhou 2 vezes seguidas
    FORA,
    // parte sem endereço (ex.: o banco, até a integração com o Neon na fase 2)
    SEM_VERIFICACAO,
    // tem endereço, mas ainda não houve verificação desde que o Ward ligou
    VERIFICANDO
}
