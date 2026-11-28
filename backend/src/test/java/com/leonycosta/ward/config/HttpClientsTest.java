package com.leonycosta.ward.config;

import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// What Ward reads from an outside service has a timeout and a size limit: a service that answers forever, or with
// gigabytes, cannot hold Ward's memory.
class HttpClientsTest {

    private MockWebServer server;

    @BeforeEach
    void start() throws Exception {
        server = new MockWebServer();
        server.start();
    }

    @AfterEach
    void stop() {
        server.close();
    }

    private RestClient client(long most) {
        return RestClient.builder().requestFactory(HttpClients.withTimeout(Duration.ofSeconds(5), most)).build();
    }

    @Test
    void anAnswerWithinTheLimitIsRead() {
        server.enqueue(new MockResponse.Builder().body("x".repeat(1000)).build());

        assertThat(client(1000).get().uri(server.url("/").uri()).retrieve().body(String.class)).hasSize(1000);
    }

    @Test
    void anAnswerOverTheLimitFails() {
        server.enqueue(new MockResponse.Builder().body("x".repeat(1001)).build());

        assertThatThrownBy(() -> client(1000).get().uri(server.url("/").uri()).retrieve().body(String.class))
                .hasStackTraceContaining("over 1000 bytes");
    }

    @Test
    void theDefaultLimitIsGenerousForTheBiggestStatusPage() {
        assertThat(HttpClients.MAX_RESPONSE_BYTES).isEqualTo(32L * 1024 * 1024);
    }
}
