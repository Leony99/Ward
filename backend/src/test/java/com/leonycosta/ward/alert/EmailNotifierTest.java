package com.leonycosta.ward.alert;

import com.jayway.jsonpath.JsonPath;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// E-mail via Resend: the fake server plays the Resend API.
class EmailNotifierTest {

    private static final Notice REPORT = new Notice("Pack — API went down · check of 06:00",
            List.of("✕ API · https://api.pack.com/health · HTTP 503", "Dashboard: https://ward.test"), Notice.Tone.BAD);

    private MockWebServer resend;
    private EmailNotifier notifier;

    @BeforeEach
    void start() throws Exception {
        resend = new MockWebServer();
        resend.start();
        String baseUrl = resend.url("/").toString().replaceAll("/$", "");
        notifier = new EmailNotifier(RestClient.builder(), baseUrl, "resend-key", "Ward <ward@test.com>");
    }

    @AfterEach
    void stop() {
        resend.close();
    }

    @Test
    void sendsToResendWithBearerAndTheTitleAsSubject() throws Exception {
        resend.enqueue(new MockResponse.Builder().code(200).body("{\"id\":\"1\"}").build());

        notifier.send("leony@test.com", REPORT);

        RecordedRequest request = resend.takeRequest();
        assertThat(request.getMethod()).isEqualTo("POST");
        assertThat(request.getUrl().encodedPath()).isEqualTo("/emails");
        assertThat(request.getHeaders().get("Authorization")).isEqualTo("Bearer resend-key");
        String body = request.getBody().utf8();
        assertThat(JsonPath.<String>read(body, "$.from")).isEqualTo("Ward <ward@test.com>");
        assertThat(JsonPath.<List<String>>read(body, "$.to")).containsExactly("leony@test.com");
        assertThat(JsonPath.<String>read(body, "$.subject")).isEqualTo("[Ward] Pack — API went down · check of 06:00");
        assertThat(JsonPath.<String>read(body, "$.text"))
                .isEqualTo("✕ API · https://api.pack.com/health · HTTP 503\nDashboard: https://ward.test");
    }

    @Test
    void response4xxThrowsDeliveryFailed() {
        resend.enqueue(new MockResponse.Builder().code(403).body("{\"message\":\"domain not verified\"}").build());

        assertThatThrownBy(() -> notifier.send("leony@test.com", REPORT))
                .isInstanceOf(DeliveryFailedException.class)
                .hasMessageContaining("403");
    }

    @Test
    void withoutKeyThrowsDeliveryFailedWithoutCalling() {
        EmailNotifier noKey = new EmailNotifier(RestClient.builder(), resend.url("/").toString(), "",
                "Ward <ward@test.com>");

        assertThatThrownBy(() -> noKey.send("leony@test.com", REPORT))
                .isInstanceOf(DeliveryFailedException.class);
        assertThat(resend.getRequestCount()).isZero();
    }
}
