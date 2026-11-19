package com.leonycosta.ward.verificacao;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

// Confere se o Ward pode chamar um endereço.
public interface ProtecaoSsrf {

    // Ao salvar uma parte e antes de cada pedido: esquema http/https, sem credenciais, host que não aponta para a
    // rede interna. Lança EnderecoBloqueadoException se não puder.
    void validar(URI uri);

    // Na hora de conectar: os IPs do host que o Ward pode usar. A conexão usa exatamente estes IPs, sem consultar
    // o DNS de novo (senão um domínio poderia responder um IP público aqui e um interno na conexão: DNS rebinding).
    // Lança EnderecoBloqueadoException se algum IP for interno.
    default InetAddress[] enderecosPermitidos(String host) throws UnknownHostException {
        return InetAddress.getAllByName(host);
    }
}
