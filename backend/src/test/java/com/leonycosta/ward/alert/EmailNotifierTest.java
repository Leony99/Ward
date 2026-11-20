package com.leonycosta.ward.alert;

import com.jayway.jsonpath.JsonPath;
import com.leonycosta.ward.config.Languages;
import com.leonycosta.ward.support.TestMessages;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// E-mail via Resend: the fake server plays the Resend API.
class EmailNotifierTest {

    private static final AlertText TEXT = new AlertText(TestMessages.messageSource());

    private MockWebServer resend;
    private EmailNotifier notifier;

    @BeforeEach
    void start() throws Exception {
        resend = new MockWebServer();
        resend.start();
        String baseUrl = resend.url("/").toString().replaceAll("/$", "");
        notifier = new EmailNotifier(RestClient.builder(), TEXT, baseUrl, "resend-key", "Ward <ward@test.com>",
                "https://ward.test");
    }

    @AfterEach
    void stop() {
        resend.close();
    }

    private static AlertMessage outage(Locale locale) {
        // 13:05 UTC = 10:05 in São Paulo
        return new AlertMessage(AlertType.DOWN, "Pack", "Pack API", "https://api.pack.com/health", 503, null,
                Instant.parse("2026-11-19T13:05:00Z"), null, locale);
    }

    @Test
    void sendsToResendWithBearerAndOutageSubject() throws Exception {
        resend.enqueue(new MockResponse.Builder().code(200).body("{\"id\":\"1\"}").build());

        notifier.send("leony@test.com", outage(Locale.ENGLISH));

        RecordedRequest request = resend.takeRequest();
        assertThat(request.getMethod()).isEqualTo("POST");
        assertThat(request.getUrl().encodedPath()).isEqualTo("/emails");
        assertThat(request.getHeaders().get("Authorization")).isEqualTo("Bearer resend-key");
        String body = request.getBody().utf8();
        assertThat(JsonPath.<String>read(body, "$.from")).isEqualTo("Ward <ward@test.com>");
        assertThat(JsonPath.<List<String>>read(body, "$.to")).containsExactly("leony@test.com");
        assertThat(JsonPath.<String>read(body, "$.subject")).isEqualTo("[Ward] Pack API is down — Pack");
        String text = JsonPath.read(body, "$.text");
        assertThat(text).contains("Address: https://api.pack.com/health", "Reason: HTTP 503", "When: Nov 19, 10:05",
                "Dashboard: https://ward.test");
    }

    @Test
    void writesInTheOwnersLanguage() throws Exception {
        resend.enqueue(new MockResponse.Builder().code(200).build());

        notifier.send("leony@test.com", outage(Languages.PT_BR));

        String body = resend.takeRequest().getBody().utf8();
        assertThat(JsonPath.<String>read(body, "$.subject")).isEqualTo("[Ward] Pack API caiu — Pack");
        assertThat(JsonPath.<String>read(body, "$.text"))
                .contains("Endereço: https://api.pack.com/health", "Motivo: HTTP 503", "Quando: 19/11 10:05");
    }

    @Test
    void recoveryTellsHowLongItWasDown() throws Exception {
        resend.enqueue(new MockResponse.Builder().code(200).build());
        AlertMessage recovered = new AlertMessage(AlertType.RECOVERED, "Pack", "Pack API", "https://api.pack.com/health",
                200, null, Instant.parse("2026-11-19T13:12:00Z"), Duration.ofMinutes(7), Locale.ENGLISH);

        notifier.send("leony@test.com", recovered);

        String body = resend.takeRequest().getBody().utf8();
        assertThat(JsonPath.<String>read(body, "$.subject")).isEqualTo("[Ward] Pack API is back up — Pack");
        assertThat(JsonPath.<String>read(body, "$.text")).contains("Down for: 7 min");
    }

    @Test
    void testHasItsOwnSubject() throws Exception {
        resend.enqueue(new MockResponse.Builder().code(200).build());

        notifier.send("leony@test.com", new AlertMessage(AlertType.TEST, "Pack", null, null, null, null,
                Instant.parse("2026-11-19T13:00:00Z"), null, Locale.ENGLISH));

        assertThat(JsonPath.<String>read(resend.takeRequest().getBody().utf8(), "$.subject"))
                .isEqualTo("[Ward] Alert test — Pack");
    }

    @Test
    void response4xxThrowsDeliveryFailed() {
        resend.enqueue(new MockResponse.Builder().code(403).body("{\"message\":\"domain not verified\"}").build());

        assertThatThrownBy(() -> notifier.send("leony@test.com", outage(Locale.ENGLISH)))
                .isInstanceOf(DeliveryFailedException.class)
                .hasMessageContaining("403");
    }

    @Test
    void withoutKeyThrowsDeliveryFailedWithoutCalling() {
        EmailNotifier noKey = new EmailNotifier(RestClient.builder(), TEXT, resend.url("/").toString(), "",
                "Ward <ward@test.com>", "https://ward.test");

        assertThatThrownBy(() -> noKey.send("leony@test.com", outage(Locale.ENGLISH)))
                .isInstanceOf(DeliveryFailedException.class);
        assertThat(resend.getRequestCount()).isZero();
    }
}
