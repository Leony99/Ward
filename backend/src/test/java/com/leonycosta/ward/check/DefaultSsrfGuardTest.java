package com.leonycosta.ward.check;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// Ward calls the addresses people register. Without this guard, someone could register an internal address
// (e.g. 169.254.169.254, which on Google Cloud hands out the server's credentials) and see the response.
class DefaultSsrfGuardTest {

    // Fake DNS: each name resolves to the IPs in the list (IPs written as text do not query the real DNS)
    private static DefaultSsrfGuard withDns(Map<String, String[]> dns) {
        return new DefaultSsrfGuard(host -> {
            String[] ips = dns.get(host);
            if (ips == null) {
                throw new UnknownHostException(host);
            }
            InetAddress[] addresses = new InetAddress[ips.length];
            for (int i = 0; i < ips.length; i++) {
                addresses[i] = InetAddress.getByName(ips[i]);
            }
            return addresses;
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"127.0.0.1", "10.1.2.3", "172.20.0.1", "192.168.0.10", "169.254.169.254", "100.64.0.1",
            "0.0.0.0", "255.255.255.255", "240.0.0.1", "224.0.0.1",
            "::1", "fd00::1", "fe80::1", "::ffff:10.0.0.1", "64:ff9b::a00:1", "::"})
    void internalIpIsBlocked(String ip) {
        DefaultSsrfGuard guard = withDns(Map.of("site.com", new String[]{ip}));

        assertThatThrownBy(() -> guard.check(URI.create("https://site.com/health")))
                .isInstanceOf(BlockedAddressException.class)
                .hasMessage("blocked address");
    }

    @ParameterizedTest
    @ValueSource(strings = {"8.8.8.8", "2606:4700::1111", "200.147.3.157"})
    void publicIpIsAllowed(String ip) {
        DefaultSsrfGuard guard = withDns(Map.of("site.com", new String[]{ip}));

        assertThatCode(() -> guard.check(URI.create("https://site.com/health"))).doesNotThrowAnyException();
    }

    @Test
    void ipWrittenDirectlyInTheUrlIsAlsoChecked() {
        DefaultSsrfGuard guard = withDns(Map.of("169.254.169.254", new String[]{"169.254.169.254"}));

        assertThatThrownBy(() -> guard.check(URI.create("http://169.254.169.254/computeMetadata/v1/")))
                .isInstanceOf(BlockedAddressException.class);
    }

    @Test
    void nameWithAPublicAndAPrivateIpIsBlocked() {
        DefaultSsrfGuard guard = withDns(Map.of("mixed.com", new String[]{"8.8.8.8", "10.0.0.5"}));

        assertThatThrownBy(() -> guard.check(URI.create("https://mixed.com")))
                .isInstanceOf(BlockedAddressException.class);
    }

    @Test
    void ftpIsBlocked() {
        DefaultSsrfGuard guard = withDns(Map.of("site.com", new String[]{"8.8.8.8"}));

        assertThatThrownBy(() -> guard.check(URI.create("ftp://site.com/file")))
                .isInstanceOf(BlockedAddressException.class);
    }

    @Test
    void urlWithCredentialsIsBlocked() {
        DefaultSsrfGuard guard = withDns(Map.of("site.com", new String[]{"8.8.8.8"}));

        assertThatThrownBy(() -> guard.check(URI.create("https://user:password@site.com/")))
                .isInstanceOf(BlockedAddressException.class);
    }

    @Test
    void urlWithoutHostIsBlocked() {
        DefaultSsrfGuard guard = withDns(Map.of());

        assertThatThrownBy(() -> guard.check(URI.create("https:///path")))
                .isInstanceOf(BlockedAddressException.class);
    }

    @Test
    void hostThatDoesNotResolveIsNotBlockedHere() {
        // without an IP there is no way to reach an internal address; the check reports "down" by itself
        DefaultSsrfGuard guard = withDns(Map.of());

        assertThatCode(() -> guard.check(URI.create("https://does-not-exist.invalid"))).doesNotThrowAnyException();
    }
}
