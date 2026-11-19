package com.leonycosta.ward.verificacao;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import java.io.InterruptedIOException;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

// Verificação HTTP: um GET no endereço da parte, com o OkHttp.
//
//   - No ar = a resposta final é 2xx ou 3xx. Qualquer outra coisa (4xx, 5xx, tempo esgotado, erro de rede) = fora.
//   - Os redirecionamentos são seguidos à mão, até 3, para a ProtecaoSsrf conferir CADA destino antes do pedido
//     (um site poderia redirecionar o Ward para um endereço interno).
//   - Os nomes são resolvidos pela própria ProtecaoSsrf (Dns do OkHttp): a conexão usa exatamente os IPs que ela
//     conferiu, sem uma segunda consulta ao DNS. Isso fecha o DNS rebinding (um domínio que responde um IP público
//     na conferência e um interno na conexão).
//   - O corpo da resposta não é lido: só interessa o código. A resposta é fechada assim que os cabeçalhos chegam,
//     para um corpo grande ou travado não segurar a verificação.
public class VerificadorHttp implements Verificador {

    private static final int MAX_REDIRECIONAMENTOS = 3;

    private final OkHttpClient cliente;
    private final ProtecaoSsrf protecao;
    private final Clock relogio;

    public VerificadorHttp(ProtecaoSsrf protecao, Duration tempoLimite, Clock relogio) {
        this.protecao = protecao;
        this.relogio = relogio;
        this.cliente = new OkHttpClient.Builder()
                .followRedirects(false)            // quem segue os redirecionamentos é este código, conferindo cada um
                .followSslRedirects(false)
                .retryOnConnectionFailure(false)   // uma tentativa por ciclo: sem isso, uma falha poderia dobrar o tempo
                .connectTimeout(tempoLimite)
                .readTimeout(tempoLimite)
                .callTimeout(tempoLimite)          // teto da chamada inteira
                .dns(this::resolver)
                .build();
    }

    // O Dns do OkHttp: resolve e confere com a proteção. Bloqueado vira uma UnknownHostException própria,
    // que é como o OkHttp espera ser avisado de que não há para onde conectar.
    private List<InetAddress> resolver(String host) throws UnknownHostException {
        try {
            return List.of(protecao.enderecosPermitidos(host));
        } catch (EnderecoBloqueadoException e) {
            throw new BloqueadoNoDns(host);
        }
    }

    @Override
    public ResultadoVerificacao verificar(String url) {
        Instant em = relogio.instant();
        long inicio = System.nanoTime();
        try {
            URI uri = URI.create(url);
            for (int redirecionamentos = 0; ; redirecionamentos++) {
                protecao.validar(uri);
                int codigo;
                String destino;
                // fechar a resposta sem ler o corpo cancela o resto do download
                try (Response resposta = cliente.newCall(pedido(uri)).execute()) {
                    codigo = resposta.code();
                    destino = resposta.header("Location");
                }

                if (codigo >= 300 && codigo < 400 && destino != null) {
                    if (redirecionamentos == MAX_REDIRECIONAMENTOS) {
                        return fora("redirecionamentos demais", inicio, em);
                    }
                    uri = uri.resolve(destino);
                    continue;
                }
                boolean noAr = codigo >= 200 && codigo < 400;
                return new ResultadoVerificacao(noAr, codigo, null, ms(inicio), em);
            }
        } catch (EnderecoBloqueadoException e) {
            return fora(e.getMessage(), inicio, em);
        } catch (Exception e) {
            return fora(motivo(e), inicio, em);
        }
    }

    private static Request pedido(URI uri) {
        HttpUrl url = HttpUrl.get(uri.toString());
        return new Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", "Ward/1.0 (verificador de disponibilidade)")
                .build();
    }

    private static ResultadoVerificacao fora(String erro, long inicio, Instant em) {
        return new ResultadoVerificacao(false, null, erro, ms(inicio), em);
    }

    private static long ms(long inicio) {
        return Duration.ofNanos(System.nanoTime() - inicio).toMillis();
    }

    // Um texto curto para a tela e para o alerta
    private static String motivo(Exception e) {
        Throwable causa = e;
        while (true) {
            if (causa instanceof BloqueadoNoDns) {
                return "endereço bloqueado";
            }
            if (causa instanceof InterruptedIOException) {   // SocketTimeoutException e o callTimeout do OkHttp
                return "tempo esgotado";
            }
            if (causa instanceof UnknownHostException) {
                return "host não encontrado";
            }
            if (causa instanceof ConnectException) {
                return "conexão recusada";
            }
            if (causa.getCause() == null || causa.getCause() == causa) {
                break;
            }
            causa = causa.getCause();
        }
        if (e instanceof IllegalArgumentException) {
            return "endereço inválido";
        }
        String mensagem = causa.getMessage() != null ? causa.getMessage() : causa.getClass().getSimpleName();
        return mensagem.length() > 200 ? mensagem.substring(0, 200) : mensagem;
    }

    // O host resolve para um IP interno: não há para onde conectar
    private static final class BloqueadoNoDns extends UnknownHostException {

        private static final long serialVersionUID = 1L;

        BloqueadoNoDns(String host) {
            super("endereço bloqueado: " + host);
        }
    }
}
