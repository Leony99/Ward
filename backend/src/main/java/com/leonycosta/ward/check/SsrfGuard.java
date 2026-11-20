package com.leonycosta.ward.check;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

// Decides whether Ward may call an address.
public interface SsrfGuard {

    // When saving a component and before every request: http/https scheme, no credentials, a host that does not point
    // to the internal network. Throws BlockedAddressException if it may not.
    void check(URI uri);

    // At connection time: the host's IPs Ward may use. The connection uses exactly these IPs, without querying DNS
    // again (otherwise a domain could answer a public IP here and an internal one at connection time: DNS rebinding).
    // Throws BlockedAddressException if any IP is internal.
    default InetAddress[] allowedAddresses(String host) throws UnknownHostException {
        return InetAddress.getAllByName(host);
    }
}
