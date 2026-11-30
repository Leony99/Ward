package com.leonycosta.ward.alert;

import com.leonycosta.ward.config.HttpClients;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Map;

// Discord: a POST to the channel's webhook with an "embed" (the message card) colored by the tone (red: something down; mint: all up; cyan: test).
// Error messages never include the webhook URL: whoever has the URL can post in the channel.
@Component
public class DiscordNotifier implements Notifier {

    private static final int RED = 0xff6b81;
    private static final int MINT = 0x9cffc8;
    private static final int CYAN = 0x62f0ff;
    private static final int YELLOW = 0xffd166;

    private final RestClient discord;

    public DiscordNotifier(RestClient.Builder builder) {
        this.discord = builder.clone().requestFactory(HttpClients.withTimeout(HttpClients.TIMEOUT)).build();
    }

    @Override
    public ChannelType type() {
        return ChannelType.DISCORD;
    }

    @Override
    public void send(String webhook, Notice notice) {
        int color = switch (notice.tone()) {
            case BAD -> RED;
            case GOOD -> MINT;
            case WARN -> YELLOW;
            case INFO -> CYAN;
        };
        // A blank line between the title and the lines: Discord trims a description's leading blank lines, but not a
        // line holding a zero-width space
        Map<String, Object> embed = Map.of(
                "title", notice.title(),
                "description", "​\n" + String.join("\n", notice.lines()),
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
