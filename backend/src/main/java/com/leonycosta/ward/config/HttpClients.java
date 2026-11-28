package com.leonycosta.ward.config;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.InterceptingClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

// Outgoing HTTP calls (GitHub on sign-in, Resend, Discord, the providers and their status pages) always have a timeout
// and a size limit: without them, an outside service that hangs, or answers with gigabytes, would hold sign-in, the
// check cycle or Ward's memory. The limit (MAX_RESPONSE_BYTES) is well above the biggest real answer (Google's whole
// incident history, a few MB).
public final class HttpClients {

    public static final Duration TIMEOUT = Duration.ofSeconds(10);
    public static final long MAX_RESPONSE_BYTES = 32L * 1024 * 1024;

    private HttpClients() {
    }

    // For RestClient.Builder.requestFactory(...): the same limit to connect and for the response to arrive
    public static ClientHttpRequestFactory withTimeout(Duration timeout) {
        return withTimeout(timeout, MAX_RESPONSE_BYTES);
    }

    static ClientHttpRequestFactory withTimeout(Duration timeout, long most) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(timeout).build());
        factory.setReadTimeout(timeout);
        ClientHttpRequestInterceptor limit = (request, body, execution) -> new Limited(execution.execute(request, body), most);
        return new InterceptingClientHttpRequestFactory(factory, List.of(limit));
    }

    // The answer, read at most up to the limit
    private static final class Limited implements ClientHttpResponse {

        private final ClientHttpResponse response;
        private final long most;
        private InputStream body;

        Limited(ClientHttpResponse response, long most) {
            this.response = response;
            this.most = most;
        }

        @Override
        public InputStream getBody() throws IOException {
            if (body == null) {
                body = new FilterInputStream(response.getBody()) {
                    private long read;

                    @Override
                    public int read() throws IOException {
                        int b = super.read();
                        if (b != -1) {
                            count(1);
                        }
                        return b;
                    }

                    @Override
                    public int read(byte[] buffer, int offset, int length) throws IOException {
                        int n = super.read(buffer, offset, length);
                        if (n > 0) {
                            count(n);
                        }
                        return n;
                    }

                    private void count(int n) throws IOException {
                        read += n;
                        if (read > most) {
                            throw new IOException("answer over " + most + " bytes");
                        }
                    }
                };
            }
            return body;
        }

        @Override
        public HttpStatusCode getStatusCode() throws IOException {
            return response.getStatusCode();
        }

        @Override
        public String getStatusText() throws IOException {
            return response.getStatusText();
        }

        @Override
        public HttpHeaders getHeaders() {
            return response.getHeaders();
        }

        @Override
        public void close() {
            response.close();
        }
    }
}
