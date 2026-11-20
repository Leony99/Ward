package com.leonycosta.ward.config;

import org.springframework.http.client.JdkClientHttpRequestFactory;

import java.net.http.HttpClient;
import java.time.Duration;

// Outgoing HTTP calls (GitHub on sign-in, Resend, Discord) always have a timeout: without one, an outside service
// that hangs would hold sign-in or the check cycle indefinitely.
public final class HttpClients {

    public static final Duration TIMEOUT = Duration.ofSeconds(10);

    private HttpClients() {
    }

    // For RestClient.Builder.requestFactory(...): the same limit to connect and for the response to arrive
    public static JdkClientHttpRequestFactory withTimeout(Duration timeout) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(timeout).build());
        factory.setReadTimeout(timeout);
        return factory;
    }
}
