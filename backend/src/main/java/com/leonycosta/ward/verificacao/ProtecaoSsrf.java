package com.leonycosta.ward.verificacao;

import java.net.URI;

// Confere se o Ward pode chamar um endereço. Lança EnderecoBloqueadoException se não puder.
// Usada ao salvar uma parte e de novo antes de cada pedido da verificação (inclusive em cada redirecionamento).
public interface ProtecaoSsrf {

    void validar(URI uri);
}
