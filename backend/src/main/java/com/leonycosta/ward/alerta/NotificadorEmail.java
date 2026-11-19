package com.leonycosta.ward.alerta;

import com.leonycosta.ward.config.ClienteHttp;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Map;

// E-mail pela API do Resend (POST /emails). Sem domínio verificado no Resend, o remetente é
// onboarding@resend.dev e só o e-mail do dono da conta Resend recebe, o que basta enquanto o Ward for só dele.
@Component
public class NotificadorEmail implements Notificador {

    private final RestClient resend;
    private final String chave;
    private final String remetente;
    private final String urlPainel;

    public NotificadorEmail(RestClient.Builder builder,
                            @Value("${ward.resend.url:https://api.resend.com}") String baseUrl,
                            @Value("${ward.resend.chave}") String chave,
                            @Value("${ward.resend.remetente}") String remetente,
                            @Value("${ward.url-painel}") String urlPainel) {
        this.resend = builder.clone().baseUrl(baseUrl).requestFactory(ClienteHttp.comTempoLimite(ClienteHttp.TEMPO_LIMITE)).build();
        this.chave = chave;
        this.remetente = remetente;
        this.urlPainel = urlPainel;
    }

    @Override
    public TipoCanal tipo() {
        return TipoCanal.EMAIL;
    }

    @Override
    public void enviar(String destino, MensagemAlerta mensagem) {
        if (chave == null || chave.isBlank()) {
            throw new FalhaNoEnvio("E-mail não configurado (falta RESEND_API_KEY).");
        }
        Map<String, Object> corpo = Map.of(
                "from", remetente,
                "to", List.of(destino),
                "subject", "[Ward] " + TextoAlerta.titulo(mensagem),
                "text", String.join("\n", TextoAlerta.linhas(mensagem, urlPainel)));
        try {
            resend.post().uri("/emails")
                    .header("Authorization", "Bearer " + chave)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(corpo)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException e) {
            throw new FalhaNoEnvio("O Resend recusou o e-mail (HTTP " + e.getStatusCode().value() + ").", e);
        } catch (RestClientException e) {
            throw new FalhaNoEnvio("O Resend não respondeu.", e);
        }
    }
}
