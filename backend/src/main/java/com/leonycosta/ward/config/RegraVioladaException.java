package com.leonycosta.ward.config;

// 400: o pedido está bem formado, mas quebra uma regra do Ward (ex.: 11 partes, endereço bloqueado).
// A mensagem vai para a tela, então precisa ser compreensível.
public class RegraVioladaException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public RegraVioladaException(String mensagem) {
        super(mensagem);
    }
}
