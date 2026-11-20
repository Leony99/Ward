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

// E-mail through the Resend API (POST /emails). Without a verified domain on Resend, the sender is
// onboarding@resend.dev and only the Resend account owner's e-mail receives it, which is enough while Ward has one owner.
@Component
public class EmailNotifier implements Notifier {

    private final RestClient resend;
    private final String apiKey;
    private final String sender;
    private final String dashboardUrl;
    private final AlertText text;

    public EmailNotifier(RestClient.Builder builder, AlertText text,
                         @Value("${ward.resend.url:https://api.resend.com}") String baseUrl,
                         @Value("${ward.resend.api-key}") String apiKey,
                         @Value("${ward.resend.sender}") String sender,
                         @Value("${ward.dashboard-url}") String dashboardUrl) {
        this.resend = builder.clone().baseUrl(baseUrl).requestFactory(HttpClients.withTimeout(HttpClients.TIMEOUT)).build();
        this.apiKey = apiKey;
        this.sender = sender;
        this.dashboardUrl = dashboardUrl;
        this.text = text;
    }

    @Override
    public ChannelType type() {
        return ChannelType.EMAIL;
    }

    @Override
    public void send(String target, AlertMessage message) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new DeliveryFailedException("error.delivery.email-not-configured");
        }
        Map<String, Object> body = Map.of(
                "from", sender,
                "to", List.of(target),
                "subject", "[Ward] " + text.title(message),
                "text", String.join("\n", text.lines(message, dashboardUrl)));
        try {
            resend.post().uri("/emails")
                    .header("Authorization", "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException e) {
            throw new DeliveryFailedException(e, "error.delivery.resend-refused", String.valueOf(e.getStatusCode().value()));
        } catch (RestClientException e) {
            throw new DeliveryFailedException(e, "error.delivery.resend-unavailable");
        }
    }
}
