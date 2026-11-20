package com.leonycosta.ward.check;

import org.springframework.stereotype.Component;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Locale;

// SSRF (Server-Side Request Forgery): making the server call an address only it can reach.
// On Cloud Run, http://169.254.169.254 hands out the server's own credentials; other internal addresses may expose
// services that should not be visible from outside. So, before calling an address:
//
//   1. only http and https, with a host and no user/password in the URL;
//   2. the name is resolved to IPs, and if ANY of them is internal the address is blocked
//      (a name can point to a public and a private IP at the same time).
//
// A name that does not resolve passes check(): without an IP there is nowhere to go, and the check reports "down".
//
// At connection time, HttpChecker uses allowedAddresses (resolve + verify) and only connects to those IPs: that way a
// domain cannot answer a public IP when verified and an internal one when connecting (DNS rebinding).
@Component
public class DefaultSsrfGuard implements SsrfGuard {

    // Who turns a name into IPs. In tests it is a fake DNS.
    @FunctionalInterface
    public interface Resolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    private final Resolver resolver;

    public DefaultSsrfGuard() {
        this(InetAddress::getAllByName);
    }

    public DefaultSsrfGuard(Resolver resolver) {
        this.resolver = resolver;
    }

    @Override
    public void check(URI uri) {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw new BlockedAddressException();
        }
        if (uri.getRawUserInfo() != null || uri.getHost() == null || uri.getHost().isBlank()) {
            throw new BlockedAddressException();
        }
        // IPv6 in a URL comes between brackets: https://[::1]/
        String host = uri.getHost().replace("[", "").replace("]", "");
        try {
            allowedAddresses(host);
        } catch (UnknownHostException e) {
            // without an IP there is nowhere to go: the check reports "host not found" by itself
        }
    }

    // Resolves and verifies in a single step. HttpChecker connects to exactly these IPs (without a second DNS query),
    // so a domain cannot switch to an internal IP between verification and connection.
    @Override
    public InetAddress[] allowedAddresses(String host) throws UnknownHostException {
        InetAddress[] ips = resolver.resolve(host);
        if (ips.length == 0 || Arrays.stream(ips).anyMatch(DefaultSsrfGuard::isInternal)) {
            throw new BlockedAddressException();
        }
        return ips;
    }

    // IPv4 written inside IPv6 (e.g. ::ffff:10.0.0.1) already comes from Java as IPv4.
    static boolean isInternal(InetAddress ip) {
        if (ip.isAnyLocalAddress() || ip.isLoopbackAddress() || ip.isLinkLocalAddress()
                || ip.isSiteLocalAddress() || ip.isMulticastAddress()) {
            return true;
        }
        byte[] b = ip.getAddress();
        if (ip instanceof Inet6Address) {
            int first = b[0] & 0xff;
            // fc00::/7: IPv6 private network (Unique Local Address)
            if ((first & 0xfe) == 0xfc) {
                return true;
            }
            // 64:ff9b::/96: translation to IPv4 (NAT64). Checks the IPv4 inside.
            if (b[0] == 0 && (b[1] & 0xff) == 0x64 && (b[2] & 0xff) == 0xff && (b[3] & 0xff) == 0x9b) {
                return isInternalIpv4(Arrays.copyOfRange(b, 12, 16));
            }
            return false;
        }
        return isInternalIpv4(b);
    }

    // IPv4 ranges that are not the public internet and that Java's methods above do not cover.
    private static boolean isInternalIpv4(byte[] b) {
        int a = b[0] & 0xff;
        int s = b[1] & 0xff;
        return a == 0                                   // 0.0.0.0/8: "this network"
                || a == 10 || a == 127                  // private and loopback
                || (a == 100 && s >= 64 && s <= 127)    // 100.64.0.0/10: CGNAT (carrier network)
                || (a == 169 && s == 254)               // link-local, includes 169.254.169.254
                || (a == 172 && s >= 16 && s <= 31)     // private
                || (a == 192 && s == 168)               // private
                || (a == 198 && (s == 18 || s == 19))   // 198.18.0.0/15: network testing
                || a >= 224;                            // multicast, reserved (240/4) and broadcast
    }
}
