package com.leonycosta.ward.check;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import java.io.InterruptedIOException;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

// HTTP check: a GET on the component's url, with OkHttp.
//
//   - Up = the final response is 2xx or 3xx. Anything else (4xx, 5xx, timeout, network error) = down.
//   - Redirects are followed by hand, up to 3, so the SsrfGuard checks EVERY destination before the request
//     (a site could redirect Ward to an internal address).
//   - Names are resolved by the SsrfGuard itself (OkHttp's Dns): the connection uses exactly the IPs it verified,
//     without a second DNS query. That closes DNS rebinding (a domain that answers a public IP when verified and an
//     internal one when connecting).
//   - The response body is not read: only the status code matters. The response is closed as soon as the headers
//     arrive, so a large or stalled body does not hold the check.
public class HttpChecker implements Checker {

    private static final int MAX_REDIRECTS = 3;

    private final OkHttpClient client;
    private final SsrfGuard ssrfGuard;
    private final Clock clock;

    public HttpChecker(SsrfGuard ssrfGuard, Duration timeout, Clock clock) {
        this.ssrfGuard = ssrfGuard;
        this.clock = clock;
        this.client = new OkHttpClient.Builder()
                .followRedirects(false)            // this code follows redirects itself, checking each one
                .followSslRedirects(false)
                .retryOnConnectionFailure(false)   // one attempt per cycle: otherwise a failure could double the time
                .connectTimeout(timeout)
                .readTimeout(timeout)
                .callTimeout(timeout)              // ceiling for the whole call
                .dns(this::resolve)
                .build();
    }

    // OkHttp's Dns: resolves and verifies with the guard. A blocked host becomes our own UnknownHostException, which
    // is how OkHttp expects to be told there is nowhere to connect.
    private List<InetAddress> resolve(String host) throws UnknownHostException {
        try {
            return List.of(ssrfGuard.allowedAddresses(host));
        } catch (BlockedAddressException e) {
            throw new BlockedByDns(host);
        }
    }

    @Override
    public CheckResult check(String url) {
        Instant at = clock.instant();
        long start = System.nanoTime();
        try {
            URI uri = URI.create(url);
            for (int redirects = 0; ; redirects++) {
                ssrfGuard.check(uri);
                int status;
                String location;
                // closing the response without reading the body cancels the rest of the download
                try (Response response = client.newCall(request(uri)).execute()) {
                    status = response.code();
                    location = response.header("Location");
                }

                if (status >= 300 && status < 400 && location != null) {
                    if (redirects == MAX_REDIRECTS) {
                        return down("too many redirects", start, at);
                    }
                    uri = uri.resolve(location);
                    continue;
                }
                boolean up = status >= 200 && status < 400;
                return new CheckResult(up, status, null, ms(start), at);
            }
        } catch (BlockedAddressException e) {
            return down(e.getMessage(), start, at);
        } catch (Exception e) {
            return down(reason(e), start, at);
        }
    }

    private static Request request(URI uri) {
        HttpUrl url = HttpUrl.get(uri.toString());
        return new Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", "Ward/1.0 (availability checker)")
                .build();
    }

    private static CheckResult down(String error, long start, Instant at) {
        return new CheckResult(false, null, error, ms(start), at);
    }

    private static long ms(long start) {
        return Duration.ofNanos(System.nanoTime() - start).toMillis();
    }

    // A short text for the screen and for the alert
    private static String reason(Exception e) {
        Throwable cause = e;
        while (true) {
            if (cause instanceof BlockedByDns) {
                return "blocked address";
            }
            if (cause instanceof InterruptedIOException) {   // SocketTimeoutException and OkHttp's callTimeout
                return "timed out";
            }
            if (cause instanceof UnknownHostException) {
                return "host not found";
            }
            if (cause instanceof ConnectException) {
                return "connection refused";
            }
            if (cause.getCause() == null || cause.getCause() == cause) {
                break;
            }
            cause = cause.getCause();
        }
        if (e instanceof IllegalArgumentException) {
            return "invalid address";
        }
        String message = cause.getMessage() != null ? cause.getMessage() : cause.getClass().getSimpleName();
        return message.length() > 200 ? message.substring(0, 200) : message;
    }

    // The host resolves to an internal IP: there is nowhere to connect
    private static final class BlockedByDns extends UnknownHostException {

        private static final long serialVersionUID = 1L;

        BlockedByDns(String host) {
            super("blocked address: " + host);
        }
    }
}
