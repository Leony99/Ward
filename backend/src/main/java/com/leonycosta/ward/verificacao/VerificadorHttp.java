package com.leonycosta.ward.verificacao;

import java.io.InputStream;
import java.net.ConnectException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

// Verificação HTTP: um GET no endereço da parte.
//
//   - No ar = a resposta final é 2xx ou 3xx. Qualquer outra coisa (4xx, 5xx, tempo esgotado, erro de rede) = fora.
//   - Os redirecionamentos são seguidos à mão, até 3, para a ProtecaoSsrf conferir CADA destino antes do pedido
//     (um site poderia redirecionar o Ward para um endereço interno).
//   - O corpo da resposta não é lido: só interessa o código. Ele é fechado assim que os cabeçalhos chegam,
//     para um corpo grande ou travado não segurar a verificação.
public class VerificadorHttp implements Verificador {

    private static final int MAX_REDIRECIONAMENTOS = 3;

    private final HttpClient cliente;
    private final ProtecaoSsrf protecao;
    private final Duration tempoLimite;
    private final Clock relogio;

    // o cliente precisa vir com followRedirects(NEVER): quem segue os redirecionamentos é este código
    public VerificadorHttp(HttpClient cliente, ProtecaoSsrf protecao, Duration tempoLimite, Clock relogio) {
        this.cliente = cliente;
        this.protecao = protecao;
        this.tempoLimite = tempoLimite;
        this.relogio = relogio;
    }

    @Override
    public ResultadoVerificacao verificar(String url) {
        Instant em = relogio.instant();
        long inicio = System.nanoTime();
        try {
            URI uri = URI.create(url);
            for (int redirecionamentos = 0; ; redirecionamentos++) {
                protecao.validar(uri);
                HttpResponse<InputStream> resposta = cliente.send(pedido(uri), HttpResponse.BodyHandlers.ofInputStream());
                // o send volta assim que os cabeçalhos chegam; fechar o corpo sem ler cancela o resto do download
                // (o tempo limite do HttpRequest só vale até os cabeçalhos: um corpo travado seguraria a verificação)
                resposta.body().close();
                int codigo = resposta.statusCode();
                Optional<String> destino = resposta.headers().firstValue("Location");

                if (codigo >= 300 && codigo < 400 && destino.isPresent()) {
                    if (redirecionamentos == MAX_REDIRECIONAMENTOS) {
                        return fora(null, "redirecionamentos demais", inicio, em);
                    }
                    uri = uri.resolve(destino.get());
                    continue;
                }
                boolean noAr = codigo >= 200 && codigo < 400;
                return new ResultadoVerificacao(noAr, codigo, null, ms(inicio), em);
            }
        } catch (EnderecoBloqueadoException e) {
            return fora(null, e.getMessage(), inicio, em);
        } catch (HttpTimeoutException e) {
            return fora(null, "tempo esgotado", inicio, em);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return fora(null, "verificação interrompida", inicio, em);
        } catch (Exception e) {
            return fora(null, motivo(e), inicio, em);
        }
    }

    private HttpRequest pedido(URI uri) {
        return HttpRequest.newBuilder(uri)
                .GET()
                .timeout(tempoLimite)
                .header("User-Agent", "Ward/1.0 (verificador de disponibilidade)")
                .build();
    }

    private static ResultadoVerificacao fora(Integer codigo, String erro, long inicio, Instant em) {
        return new ResultadoVerificacao(false, codigo, erro, ms(inicio), em);
    }

    private static long ms(long inicio) {
        return Duration.ofNanos(System.nanoTime() - inicio).toMillis();
    }

    // Um texto curto para a tela e para o alerta. Os erros de rede do Java às vezes vêm sem mensagem
    // ou com a causa real lá dentro.
    private static String motivo(Exception e) {
        Throwable causa = e;
        while (causa.getCause() != null && causa.getCause() != causa) {
            causa = causa.getCause();
        }
        if (causa instanceof UnknownHostException) {
            return "host não encontrado";
        }
        if (causa instanceof ConnectException) {
            return "conexão recusada";
        }
        if (e instanceof IllegalArgumentException) {
            return "endereço inválido";
        }
        String mensagem = causa.getMessage() != null ? causa.getMessage() : causa.getClass().getSimpleName();
        return mensagem.length() > 200 ? mensagem.substring(0, 200) : mensagem;
    }
}
