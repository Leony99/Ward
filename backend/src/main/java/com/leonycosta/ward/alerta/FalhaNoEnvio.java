package com.leonycosta.ward.alerta;

// O canal recusou ou não respondeu (Resend fora, webhook apagado...). A mensagem nunca leva o destino,
// porque o webhook do Discord é um segredo.
public class FalhaNoEnvio extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public FalhaNoEnvio(String mensagem) {
        super(mensagem);
    }

    public FalhaNoEnvio(String mensagem, Throwable causa) {
        super(mensagem, causa);
    }
}
