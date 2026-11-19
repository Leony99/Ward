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

// Discord: um POST no webhook do canal, com um "embed" (o cartão da mensagem) colorido pelo tipo do alerta.
// As mensagens de erro nunca levam a URL do webhook: quem tem a URL consegue postar no canal.
@Component
public class NotificadorDiscord implements Notificador {

    private static final int VERMELHO = 0xff6b81;
    private static final int MENTA = 0x9cffc8;
    private static final int CIANO = 0x62f0ff;

    private final RestClient discord;
    private final String urlPainel;

    public NotificadorDiscord(RestClient.Builder builder, @Value("${ward.url-painel}") String urlPainel) {
        this.discord = builder.clone().requestFactory(ClienteHttp.comTempoLimite(ClienteHttp.TEMPO_LIMITE)).build();
        this.urlPainel = urlPainel;
    }

    @Override
    public TipoCanal tipo() {
        return TipoCanal.DISCORD;
    }

    @Override
    public void enviar(String webhook, MensagemAlerta mensagem) {
        int cor = switch (mensagem.tipo()) {
            case CAIU -> VERMELHO;
            case VOLTOU -> MENTA;
            case TESTE -> CIANO;
        };
        Map<String, Object> embed = Map.of(
                "title", TextoAlerta.titulo(mensagem),
                "description", String.join("\n", TextoAlerta.linhas(mensagem, urlPainel)),
                "color", cor);
        try {
            discord.post().uri(webhook)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("username", "Ward", "embeds", List.of(embed)))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException e) {
            throw new FalhaNoEnvio("O Discord recusou a mensagem (HTTP " + e.getStatusCode().value() + ").");
        } catch (RestClientException e) {
            throw new FalhaNoEnvio("O Discord não respondeu.");
        }
    }
}
