package com.leonycosta.ward.verificacao;

import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

// A verificação de uma parte: um GET no endereço dela, contra um servidor HTTP falso (MockWebServer).
class VerificadorHttpTest {

    // o servidor falso roda em localhost, que a proteção de verdade bloquearia: aqui ela libera tudo
    private static final ProtecaoSsrf LIBERA_TUDO = uri -> {
    };

    private MockWebServer servidor;

    @BeforeEach
    void ligar() throws Exception {
        servidor = new MockWebServer();
        servidor.start();
    }

    @AfterEach
    void desligar() {
        servidor.close();
    }

    private static VerificadorHttp verificador(ProtecaoSsrf protecao, Duration tempoLimite) {
        return new VerificadorHttp(protecao, tempoLimite, Clock.systemUTC());
    }

    private static VerificadorHttp verificador() {
        return verificador(LIBERA_TUDO, Duration.ofSeconds(5));
    }

    private static MockResponse resposta(int codigo) {
        return new MockResponse.Builder().code(codigo).build();
    }

    private static MockResponse redirecionaPara(String destino) {
        return new MockResponse.Builder().code(301).addHeader("Location", destino).build();
    }

    @Test
    void respostaDuzentosEstaNoAr() {
        servidor.enqueue(resposta(200));

        ResultadoVerificacao r = verificador().verificar(servidor.url("/saude").toString());

        assertThat(r.noAr()).isTrue();
        assertThat(r.codigoHttp()).isEqualTo(200);
        assertThat(r.erro()).isNull();
        assertThat(r.latenciaMs()).isGreaterThanOrEqualTo(0);
        assertThat(r.em()).isNotNull();
    }

    @Test
    void respostaQuinhentosEstaFora() {
        servidor.enqueue(resposta(503));

        ResultadoVerificacao r = verificador().verificar(servidor.url("/saude").toString());

        assertThat(r.noAr()).isFalse();
        assertThat(r.codigoHttp()).isEqualTo(503);
    }

    @Test
    void redirecionamentoSeguidoAteDuzentos() {
        servidor.enqueue(redirecionaPara("/novo"));
        servidor.enqueue(resposta(200));

        ResultadoVerificacao r = verificador().verificar(servidor.url("/antigo").toString());

        assertThat(r.noAr()).isTrue();
        assertThat(r.codigoHttp()).isEqualTo(200);
        assertThat(servidor.getRequestCount()).isEqualTo(2);
    }

    @Test
    void quatroRedirecionamentosEFora() {
        for (int i = 0; i < 4; i++) {
            servidor.enqueue(redirecionaPara("/de-novo-" + i));
        }

        ResultadoVerificacao r = verificador().verificar(servidor.url("/inicio").toString());

        assertThat(r.noAr()).isFalse();
        assertThat(r.erro()).isEqualTo("redirecionamentos demais");
        assertThat(servidor.getRequestCount()).isEqualTo(4);
    }

    @Test
    void redirecionamentoParaEnderecoBloqueadoNaoEFeito() {
        servidor.enqueue(redirecionaPara("http://metadados.interno/computeMetadata/v1/"));
        ProtecaoSsrf bloqueiaInterno = uri -> {
            if (uri.getHost().equals("metadados.interno")) {
                throw new EnderecoBloqueadoException();
            }
        };

        ResultadoVerificacao r = verificador(bloqueiaInterno, Duration.ofSeconds(5))
                .verificar(servidor.url("/inicio").toString());

        assertThat(r.noAr()).isFalse();
        assertThat(r.erro()).isEqualTo("endereço bloqueado");
        assertThat(servidor.getRequestCount()).isEqualTo(1);
    }

    @Test
    void dnsQueTrocaDeIpEntreAConferenciaEAConexaoEBloqueado() {
        // DNS rebinding: o nome responde um IP público na primeira consulta e 127.0.0.1 nas seguintes.
        // A conexão precisa usar o IP que foi conferido, e não consultar o DNS de novo.
        AtomicInteger consultas = new AtomicInteger();
        ProtecaoSsrfPadrao protecao = new ProtecaoSsrfPadrao(host -> new InetAddress[]{
                InetAddress.getByName(consultas.getAndIncrement() == 0 ? "8.8.8.8" : "127.0.0.1")});

        ResultadoVerificacao r = verificador(protecao, Duration.ofSeconds(2))
                .verificar("http://rebind.test:" + servidor.getPort() + "/");

        assertThat(r.noAr()).isFalse();
        assertThat(r.erro()).isEqualTo("endereço bloqueado");
        assertThat(servidor.getRequestCount()).isZero();
    }

    @Test
    void conectaNoIpQueAProtecaoResolveu() {
        // "site.test" não existe no DNS de verdade: só chega no servidor se a conexão usar o IP que a proteção deu
        servidor.enqueue(resposta(200));
        ProtecaoSsrf resolveParaOServidor = new ProtecaoSsrf() {
            @Override
            public void validar(URI uri) {
            }

            @Override
            public InetAddress[] enderecosPermitidos(String host) throws UnknownHostException {
                return new InetAddress[]{InetAddress.getByName("127.0.0.1")};
            }
        };

        ResultadoVerificacao r = verificador(resolveParaOServidor, Duration.ofSeconds(2))
                .verificar("http://site.test:" + servidor.getPort() + "/saude");

        assertThat(r.noAr()).isTrue();
        assertThat(servidor.getRequestCount()).isEqualTo(1);
    }

    @Test
    void enderecoBloqueadoDeCaraNaoFazNenhumPedido() {
        ProtecaoSsrf bloqueiaTudo = uri -> {
            throw new EnderecoBloqueadoException();
        };

        ResultadoVerificacao r = verificador(bloqueiaTudo, Duration.ofSeconds(5)).verificar(servidor.url("/").toString());

        assertThat(r.noAr()).isFalse();
        assertThat(r.erro()).isEqualTo("endereço bloqueado");
        assertThat(servidor.getRequestCount()).isZero();
    }

    @Test
    void semRespostaDaTempoEsgotado() {
        servidor.enqueue(new MockResponse.Builder().code(200).headersDelay(5, TimeUnit.SECONDS).build());
        long inicio = System.nanoTime();

        ResultadoVerificacao r = verificador(LIBERA_TUDO, Duration.ofMillis(300)).verificar(servidor.url("/").toString());

        assertThat(r.noAr()).isFalse();
        assertThat(r.erro()).isEqualTo("tempo esgotado");
        assertThat(Duration.ofNanos(System.nanoTime() - inicio)).isLessThan(Duration.ofSeconds(2));
    }

    @Test
    void corpoQueDemoraNaoSeguraAVerificacao() {
        // o status chega na hora, mas o corpo demora: só o status interessa, então a verificação não espera o corpo
        servidor.enqueue(new MockResponse.Builder().code(200).body("x".repeat(10_000))
                .bodyDelay(5, TimeUnit.SECONDS).build());
        long inicio = System.nanoTime();

        ResultadoVerificacao r = verificador(LIBERA_TUDO, Duration.ofMillis(300)).verificar(servidor.url("/").toString());

        assertThat(r.noAr()).isTrue();
        assertThat(r.codigoHttp()).isEqualTo(200);
        assertThat(Duration.ofNanos(System.nanoTime() - inicio)).isLessThan(Duration.ofSeconds(2));
    }

    @Test
    void hostInexistenteEFora() {
        ResultadoVerificacao r = verificador().verificar("http://nao-existe.invalid/");

        assertThat(r.noAr()).isFalse();
        assertThat(r.codigoHttp()).isNull();
        assertThat(r.erro()).isNotBlank();
    }

    @Test
    void urlMalFormadaEForaSemExcecao() {
        ResultadoVerificacao r = verificador().verificar("isto não é uma url");

        assertThat(r.noAr()).isFalse();
        assertThat(r.erro()).isNotBlank();
    }
}
