package com.leonycosta.ward.alerta;

// Envia um alerta por um canal. Um por tipo de canal (NotificadorEmail, NotificadorDiscord).
// Lança FalhaNoEnvio se o envio não deu certo.
public interface Notificador {

    TipoCanal tipo();

    void enviar(String destino, MensagemAlerta mensagem);
}
