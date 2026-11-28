package com.leonycosta.ward.provider.neon;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;

// A Neon connection string, as the person pastes it from Neon's "Connect" dialog:
//
//   postgresql://ward_reader:<password>@ep-cool-1(-pooler).sa-east-1.aws.neon.tech(:5432)/neondb(?...)
//
// Ward takes only the user, the password, the host and the database from it. It connects only to Neon (a host under
// ".neon.tech", port 5432), so it can never be used to reach another server; and it builds its own JDBC URL
// (jdbcUrl), ignoring every parameter of the pasted string: some pgjdbc parameters (socketFactory, sslfactory…) load
// classes, and a disabled TLS must not come in through the paste. The database and user names are only letters,
// digits, "_" and "-" (NAME): an encoded "?" or "&" in the database name would otherwise add parameters to that URL
// (another PGHOST or PGPORT, sslmode=disable) after the host check.
// The password never shows in toString.
public record NeonAddress(String host, int port, String database, String user, String password, String region) {

    private static final int PORT = 5432;
    private static final String NEON = ".neon.tech";
    private static final java.util.regex.Pattern NAME = java.util.regex.Pattern.compile("[A-Za-z0-9_-]{1,63}");

    // null when the text is a Neon connection string Ward accepts; else the problem's message key
    public static Optional<String> problem(String text) {
        URI uri = uri(text);
        if (uri == null) {
            return Optional.of("key.neon-not-a-connection");
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        if (!host.endsWith(NEON) || host.length() == NEON.length() || (uri.getPort() != -1 && uri.getPort() != PORT)) {
            return Optional.of("key.neon-not-neon");
        }
        return Optional.empty();
    }

    public static Optional<NeonAddress> parse(String text) {
        if (problem(text).isPresent()) {
            return Optional.empty();
        }
        URI uri = uri(text);
        String userInfo = uri.getRawUserInfo();
        int colon = userInfo.indexOf(':');
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        return Optional.of(new NeonAddress(host, PORT, decode(uri.getRawPath().substring(1)),
                decode(userInfo.substring(0, colon)), decode(userInfo.substring(colon + 1)), region(host)));
    }

    // Ward's own JDBC URL: TLS with the certificate checked against Java's trust store, short timeouts, read-only
    // (readOnlyMode=always: every statement runs inside a read-only transaction, even with autocommit)
    public String jdbcUrl() {
        return "jdbc:postgresql://" + host + ":" + port + "/" + database
                + "?sslmode=verify-full&sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory"
                + "&connectTimeout=10&loginTimeout=10&socketTimeout=15&readOnly=true&readOnlyMode=always";
    }

    @Override
    public String toString() {
        return "NeonAddress[" + user + "@" + host + "/" + database + "]";
    }

    // A postgres(ql) URL with user, password, host and database; null otherwise
    private static URI uri(String text) {
        if (text == null) {
            return null;
        }
        URI uri;
        try {
            uri = new URI(text.strip());
        } catch (URISyntaxException e) {
            return null;
        }
        String scheme = uri.getScheme();
        if (!"postgresql".equalsIgnoreCase(scheme) && !"postgres".equalsIgnoreCase(scheme)) {
            return null;
        }
        String userInfo = uri.getRawUserInfo();
        String path = uri.getRawPath();
        if (uri.getHost() == null || userInfo == null || path == null || path.length() < 2 || path.indexOf('/', 1) != -1) {
            return null;
        }
        int colon = userInfo.indexOf(':');
        if (colon <= 0 || colon == userInfo.length() - 1) {
            return null;
        }
        if (!NAME.matcher(decode(path.substring(1))).matches() || !NAME.matcher(decode(userInfo.substring(0, colon))).matches()) {
            return null;
        }
        return uri;
    }

    // ep-cool-1.sa-east-1.aws.neon.tech → "sa-east-1"; ep-x.eastus2.azure.neon.tech → "azure-eastus2"; else null
    private static String region(String host) {
        String[] parts = host.split("\\.");
        if (parts.length != 5) {
            return null;
        }
        return "azure".equals(parts[2]) ? "azure-" + parts[1] : parts[1];
    }

    // percent-decoding only ("+" stays a plus, as in a URL's user info)
    private static String decode(String raw) {
        return URLDecoder.decode(raw.replace("+", "%2B"), StandardCharsets.UTF_8);
    }
}
