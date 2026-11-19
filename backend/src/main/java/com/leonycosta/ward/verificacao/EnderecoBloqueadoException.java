package com.leonycosta.ward.verificacao;

// O endereço aponta para a rede interna (ou não é http/https): o Ward não chama.
public class EnderecoBloqueadoException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public EnderecoBloqueadoException() {
        super("endereço bloqueado");
    }
}
