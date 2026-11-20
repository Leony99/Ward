package com.leonycosta.ward.check;

import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

// Checking a component: a GET on its address, against a fake HTTP server (MockWebServer).
class HttpCheckerTest {

    // the fake server runs on localhost, which the real guard would block: here it allows everything
    private static final SsrfGuard ALLOW_ALL = uri -> {
    };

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

    private static HttpChecker checker(SsrfGuard guard, Duration timeout) {
        return new HttpChecker(guard, timeout, Clock.systemUTC());
    }

    private static HttpChecker checker() {
        return checker(ALLOW_ALL, Duration.ofSeconds(5));
    }

    private static MockResponse response(int code) {
        return new MockResponse.Builder().code(code).build();
    }

    private static MockResponse redirectTo(String destination) {
        return new MockResponse.Builder().code(301).addHeader("Location", destination).build();
    }

    @Test
    void response200IsUp() {
        server.enqueue(response(200));

        CheckResult r = checker().check(server.url("/health").toString());

        assertThat(r.up()).isTrue();
        assertThat(r.httpStatus()).isEqualTo(200);
        assertThat(r.error()).isNull();
        assertThat(r.latencyMs()).isGreaterThanOrEqualTo(0);
        assertThat(r.at()).isNotNull();
    }

    @Test
    void response500IsDown() {
        server.enqueue(response(503));

        CheckResult r = checker().check(server.url("/health").toString());

        assertThat(r.up()).isFalse();
        assertThat(r.httpStatus()).isEqualTo(503);
    }

    @Test
    void redirectFollowedUntil200() {
        server.enqueue(redirectTo("/new"));
        server.enqueue(response(200));

        CheckResult r = checker().check(server.url("/old").toString());

        assertThat(r.up()).isTrue();
        assertThat(r.httpStatus()).isEqualTo(200);
        assertThat(server.getRequestCount()).isEqualTo(2);
    }

    @Test
    void fourRedirectsIsDown() {
        for (int i = 0; i < 4; i++) {
            server.enqueue(redirectTo("/again-" + i));
        }

        CheckResult r = checker().check(server.url("/start").toString());

        assertThat(r.up()).isFalse();
        assertThat(r.error()).isEqualTo("too many redirects");
        assertThat(server.getRequestCount()).isEqualTo(4);
    }

    @Test
    void redirectToABlockedAddressIsNotFollowed() {
        server.enqueue(redirectTo("http://metadata.internal/computeMetadata/v1/"));
        SsrfGuard blockInternal = uri -> {
            if (uri.getHost().equals("metadata.internal")) {
                throw new BlockedAddressException();
            }
        };

        CheckResult r = checker(blockInternal, Duration.ofSeconds(5)).check(server.url("/start").toString());

        assertThat(r.up()).isFalse();
        assertThat(r.error()).isEqualTo("blocked address");
        assertThat(server.getRequestCount()).isEqualTo(1);
    }

    @Test
    void dnsThatSwitchesIpBetweenCheckAndConnectionIsBlocked() {
        // DNS rebinding: the name answers a public IP on the first query and 127.0.0.1 on the next ones.
        // The connection must use the IP that was checked, not query DNS again.
        AtomicInteger queries = new AtomicInteger();
        DefaultSsrfGuard guard = new DefaultSsrfGuard(host -> new InetAddress[]{
                InetAddress.getByName(queries.getAndIncrement() == 0 ? "8.8.8.8" : "127.0.0.1")});

        CheckResult r = checker(guard, Duration.ofSeconds(2)).check("http://rebind.test:" + server.getPort() + "/");

        assertThat(r.up()).isFalse();
        assertThat(r.error()).isEqualTo("blocked address");
        assertThat(server.getRequestCount()).isZero();
    }

    @Test
    void connectsToTheIpTheGuardResolved() {
        // "site.test" does not exist in the real DNS: it only reaches the server if the connection uses the guard's IP
        server.enqueue(response(200));
        SsrfGuard resolveToTheServer = new SsrfGuard() {
            @Override
            public void check(URI uri) {
            }

            @Override
            public InetAddress[] allowedAddresses(String host) throws UnknownHostException {
                return new InetAddress[]{InetAddress.getByName("127.0.0.1")};
            }
        };

        CheckResult r = checker(resolveToTheServer, Duration.ofSeconds(2))
                .check("http://site.test:" + server.getPort() + "/health");

        assertThat(r.up()).isTrue();
        assertThat(server.getRequestCount()).isEqualTo(1);
    }

    @Test
    void addressBlockedUpFrontMakesNoRequest() {
        SsrfGuard blockAll = uri -> {
            throw new BlockedAddressException();
        };

        CheckResult r = checker(blockAll, Duration.ofSeconds(5)).check(server.url("/").toString());

        assertThat(r.up()).isFalse();
        assertThat(r.error()).isEqualTo("blocked address");
        assertThat(server.getRequestCount()).isZero();
    }

    @Test
    void noResponseTimesOut() {
        server.enqueue(new MockResponse.Builder().code(200).headersDelay(5, TimeUnit.SECONDS).build());
        long start = System.nanoTime();

        CheckResult r = checker(ALLOW_ALL, Duration.ofMillis(300)).check(server.url("/").toString());

        assertThat(r.up()).isFalse();
        assertThat(r.error()).isEqualTo("timed out");
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
    }

    @Test
    void slowBodyDoesNotHoldTheCheck() {
        // the status arrives right away, but the body is slow: only the status matters, so the check does not wait
        server.enqueue(new MockResponse.Builder().code(200).body("x".repeat(10_000))
                .bodyDelay(5, TimeUnit.SECONDS).build());
        long start = System.nanoTime();

        CheckResult r = checker(ALLOW_ALL, Duration.ofMillis(300)).check(server.url("/").toString());

        assertThat(r.up()).isTrue();
        assertThat(r.httpStatus()).isEqualTo(200);
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
    }

    @Test
    void unknownHostIsDown() {
        CheckResult r = checker().check("http://does-not-exist.invalid/");

        assertThat(r.up()).isFalse();
        assertThat(r.httpStatus()).isNull();
        assertThat(r.error()).isNotBlank();
    }

    @Test
    void malformedUrlIsDownWithoutException() {
        CheckResult r = checker().check("this is not a url");

        assertThat(r.up()).isFalse();
        assertThat(r.error()).isNotBlank();
    }
}
