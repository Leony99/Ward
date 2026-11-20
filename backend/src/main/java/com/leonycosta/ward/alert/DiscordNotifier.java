package com.leonycosta.ward.alert;

import com.leonycosta.ward.config.HttpClients;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Map;

// Discord: a POST to the channel's webhook with an "embed" (the message card) colored by the alert type.
// Error messages never include the webhook URL: whoever has the URL can post in the channel.
@Component
public class DiscordNotifier implements Notifier {

    private static final int RED = 0xff6b81;
    private static final int MINT = 0x9cffc8;
    private static final int CYAN = 0x62f0ff;

    private final RestClient discord;
    private final AlertText text;
    private final String dashboardUrl;

    public DiscordNotifier(RestClient.Builder builder, AlertText text,
                           @Value("${ward.dashboard-url}") String dashboardUrl) {
        this.text = text;
        this.discord = builder.clone().requestFactory(HttpClients.withTimeout(HttpClients.TIMEOUT)).build();
        this.dashboardUrl = dashboardUrl;
    }

    @Override
    public ChannelType type() {
        return ChannelType.DISCORD;
    }

    @Override
    public void send(String webhook, AlertMessage message) {
        int color = switch (message.type()) {
            case DOWN -> RED;
            case RECOVERED -> MINT;
            case TEST -> CYAN;
        };
        Map<String, Object> embed = Map.of(
                "title", text.title(message),
                "description", String.join("\n", text.lines(message, dashboardUrl)),
                "color", color);
        try {
            discord.post().uri(webhook)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("username", "Ward", "embeds", List.of(embed)))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException e) {
            throw new DeliveryFailedException("error.delivery.discord-refused", String.valueOf(e.getStatusCode().value()));
        } catch (RestClientException e) {
            throw new DeliveryFailedException("error.delivery.discord-unavailable");
        }
    }
}
