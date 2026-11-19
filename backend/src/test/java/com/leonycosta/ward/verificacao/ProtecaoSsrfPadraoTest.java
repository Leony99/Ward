package com.leonycosta.ward.verificacao;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// O Ward chama os endereços que as pessoas cadastram. Sem esta proteção, alguém poderia cadastrar um endereço
// interno (ex.: 169.254.169.254, que no Google Cloud entrega as credenciais do servidor) e ver a resposta.
class ProtecaoSsrfPadraoTest {

    // DNS falso: cada nome resolve para os IPs da lista (IPs escritos como texto não consultam DNS de verdade)
    private static ProtecaoSsrfPadrao comDns(Map<String, String[]> dns) {
        return new ProtecaoSsrfPadrao(host -> {
            String[] ips = dns.get(host);
            if (ips == null) {
                throw new UnknownHostException(host);
            }
            InetAddress[] enderecos = new InetAddress[ips.length];
            for (int i = 0; i < ips.length; i++) {
                enderecos[i] = InetAddress.getByName(ips[i]);
            }
            return enderecos;
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"127.0.0.1", "10.1.2.3", "172.20.0.1", "192.168.0.10", "169.254.169.254", "100.64.0.1",
            "0.0.0.0", "255.255.255.255", "240.0.0.1", "224.0.0.1",
            "::1", "fd00::1", "fe80::1", "::ffff:10.0.0.1", "64:ff9b::a00:1", "::"})
    void ipInternoEBloqueado(String ip) {
        ProtecaoSsrfPadrao protecao = comDns(Map.of("site.com", new String[]{ip}));

        assertThatThrownBy(() -> protecao.validar(URI.create("https://site.com/saude")))
                .isInstanceOf(EnderecoBloqueadoException.class)
                .hasMessage("endereço bloqueado");
    }

    @ParameterizedTest
    @ValueSource(strings = {"8.8.8.8", "2606:4700::1111", "200.147.3.157"})
    void ipPublicoELiberado(String ip) {
        ProtecaoSsrfPadrao protecao = comDns(Map.of("site.com", new String[]{ip}));

        assertThatCode(() -> protecao.validar(URI.create("https://site.com/saude"))).doesNotThrowAnyException();
    }

    @Test
    void ipEscritoDiretoNaUrlTambemEConferido() {
        ProtecaoSsrfPadrao protecao = comDns(Map.of("169.254.169.254", new String[]{"169.254.169.254"}));

        assertThatThrownBy(() -> protecao.validar(URI.create("http://169.254.169.254/computeMetadata/v1/")))
                .isInstanceOf(EnderecoBloqueadoException.class);
    }

    @Test
    void nomeComUmIpPublicoEUmPrivadoEBloqueado() {
        ProtecaoSsrfPadrao protecao = comDns(Map.of("misto.com", new String[]{"8.8.8.8", "10.0.0.5"}));

        assertThatThrownBy(() -> protecao.validar(URI.create("https://misto.com")))
                .isInstanceOf(EnderecoBloqueadoException.class);
    }

    @Test
    void ftpEBloqueado() {
        ProtecaoSsrfPadrao protecao = comDns(Map.of("site.com", new String[]{"8.8.8.8"}));

        assertThatThrownBy(() -> protecao.validar(URI.create("ftp://site.com/arquivo")))
                .isInstanceOf(EnderecoBloqueadoException.class);
    }

    @Test
    void urlComCredenciaisEBloqueada() {
        ProtecaoSsrfPadrao protecao = comDns(Map.of("site.com", new String[]{"8.8.8.8"}));

        assertThatThrownBy(() -> protecao.validar(URI.create("https://usuario:senha@site.com/")))
                .isInstanceOf(EnderecoBloqueadoException.class);
    }

    @Test
    void urlSemHostEBloqueada() {
        ProtecaoSsrfPadrao protecao = comDns(Map.of());

        assertThatThrownBy(() -> protecao.validar(URI.create("https:///caminho")))
                .isInstanceOf(EnderecoBloqueadoException.class);
    }

    @Test
    void hostQueNaoResolveNaoEBloqueadoAqui() {
        // sem IP não há como chegar a um endereço interno; a verificação vai dar "fora" por conta própria
        ProtecaoSsrfPadrao protecao = comDns(Map.of());

        assertThatCode(() -> protecao.validar(URI.create("https://nao-existe.invalid"))).doesNotThrowAnyException();
    }
}
