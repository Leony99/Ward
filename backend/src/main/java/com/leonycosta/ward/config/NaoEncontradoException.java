package com.leonycosta.ward.config;

// 404: não existe, ou é de outro usuário (os dois casos respondem igual, para não revelar o que existe).
public class NaoEncontradoException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public NaoEncontradoException(String mensagem) {
        super(mensagem);
    }
}
