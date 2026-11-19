package com.leonycosta.ward.alerta;

// Por onde um projeto avisa. WHATSAPP aparece na tela, mas ainda não pode ser ligado (em breve).
public enum TipoCanal {
    EMAIL,
    DISCORD,
    WHATSAPP;

    public boolean disponivel() {
        return this != WHATSAPP;
    }
}
