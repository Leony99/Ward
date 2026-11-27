package com.leonycosta.ward.provider.neon;

import com.leonycosta.ward.config.HttpClients;
import com.leonycosta.ward.provider.Catalog;
import com.leonycosta.ward.provider.ConnectionForm;
import com.leonycosta.ward.provider.Detail;
import com.leonycosta.ward.provider.Inspection;
import com.leonycosta.ward.provider.ProductReport;
import com.leonycosta.ward.provider.ProductStatus;
import com.leonycosta.ward.provider.Provider;
import com.leonycosta.ward.provider.ProviderConnection;
import com.leonycosta.ward.provider.Validation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

// Neon, connected directly (ConnectionForm.DIRECT): Neon's API key cannot be made read-only, so Ward connects to the
// database itself with a Postgres user that can only read, created by the person with SQL (see the "How to get a key"
// steps). The credentials are a connection string (NeonAddress).
//
//   validate: the string is a Neon one (NeonAddress) → Ward connects → the user cannot write: not a superuser, no
//             CREATEROLE / CREATEDB / BYPASSRLS, not in neon_superuser, no CREATE on the database or a schema, no
//             INSERT / UPDATE / DELETE / TRUNCATE on a table. The first power found is named, and the string refused.
//   inspect:  one product, "Neon Postgres", whose resource is the database:
//               layer 1, the provider: "Database Connectivity" in the database's region on Neon's status page
//                        (NeonStatusPage): a disruption = down, and Ward does not connect; maintenance, degraded or a
//                        security event = a warning, unless layer 2 finds worse;
//               layer 2, the database: Ward connects (it wakes a sleeping database: the project's schedule says how
//                        often). Cannot connect = down with Neon's words (a quota that ran out is said apart); the
//                        branch at its size limit (Neon's own neon.max_cluster_size) = down, at 80 % = a warning;
//                        otherwise up, with the newest successful Flyway version and the size.
//             A wrong password or a removed user is Ward losing access, not the project breaking: inspect throws, and
//             the box says "no access". A failed migration is the app's code: it never changes the status.
//
// The password never leaves this class: not in a problem, an exception or a log (Neon's messages are cleaned of it).
@Component
public class NeonProvider implements Provider {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private static final String SYSTEM_SCHEMAS =
            "n.nspname NOT LIKE 'pg\\_%' AND n.nspname <> 'information_schema'";

    private static final String PRODUCT = "postgres";
    private static final String PRODUCT_NAME = "Neon Postgres";

    private final NeonConnector connector;
    final NeonStatusPage statusPage;

    @Autowired
    public NeonProvider(NeonConnector connector, @Value("${ward.neon.status-url}") String statusUrl,
                        RestClient.Builder http, Clock clock) {
        this(connector, new NeonStatusPage(statusUrl,
                http.requestFactory(HttpClients.withTimeout(TIMEOUT)).build(), clock));
    }

    NeonProvider(NeonConnector connector, NeonStatusPage statusPage) {
        this.connector = connector;
        this.statusPage = statusPage;
    }

    @Override
    public String key() {
        return "neon";
    }

    @Override
    public String name() {
        return "Neon";
    }

    @Override
    public ConnectionForm connectionForm() {
        return ConnectionForm.DIRECT;
    }

    // What Ward watches at Neon (the Providers page); keep in step with inspect
    @Override
    public Catalog catalog() {
        return new Catalog("https://neonstatus.com", List.of(), List.of(new Catalog.CatalogProduct(PRODUCT_NAME,
                "Database Connectivity", List.of(
                        Catalog.Check.down("catalog.neon-unreachable"),
                        Catalog.Check.down("catalog.neon-quota"),
                        Catalog.Check.down("catalog.neon-full"),
                        Catalog.Check.warning("catalog.neon-close")))));
    }

    @Override
    public Validation validate(String credentials) {
        Optional<String> problem = NeonAddress.problem(credentials);
        if (problem.isPresent()) {
            return Validation.problem(Detail.of(problem.get()));
        }
        NeonAddress address = NeonAddress.parse(credentials).orElseThrow();
        try (Connection c = connector.open(address)) {
            Optional<String> power = canWrite(c);
            if (power.isPresent()) {
                return Validation.problem(Detail.of("key.neon-can-write", power.get()));
            }
        } catch (SQLException e) {
            return Validation.problem(refused(e)
                    ? Detail.of("key.neon-refused")
                    : Detail.of("key.neon-unreachable", clean(e, address)));
        }
        return Validation.ok(account(address));
    }

    @Override
    public Inspection inspect(ProviderConnection connection) {
        NeonAddress address = NeonAddress.parse(connection.credentials())
                .orElseThrow(() -> new IllegalStateException("the stored connection is not a Neon connection string"));
        List<String> resources = List.of(address.database());

        // layer 1, the provider
        Optional<NeonStatusPage.Notice> notice = statusPage.notice(address.region());
        if (notice.isPresent() && notice.get().status() == ProductStatus.DOWN) {
            return report(resources, ProductStatus.DOWN, Detail.of("detail.provider-incident", notice.get().description()));
        }

        // layer 2, the database
        Finding finding = database(address);
        if (finding.status() == ProductStatus.UP && notice.isPresent()) {
            return report(resources, ProductStatus.WARNING, Detail.of("detail.provider-notice", notice.get().description()));
        }
        return report(resources, finding.status(), finding.detail());
    }

    private record Finding(ProductStatus status, Detail detail) {
    }

    private static Inspection report(List<String> resources, ProductStatus status, Detail detail) {
        return new Inspection(List.of(new ProductReport(PRODUCT, PRODUCT_NAME, resources, status, detail)));
    }

    private Finding database(NeonAddress address) {
        try (Connection c = connector.open(address); Statement s = c.createStatement()) {
            s.execute("SET statement_timeout = '5s'");
            long size = size(s);
            long limit = limit(s);
            if (limit > 0 && size >= limit) {
                return new Finding(ProductStatus.DOWN, Detail.of("detail.neon-full", address.database(), readable(limit)));
            }
            if (limit > 0 && size * 100 / limit >= 80) {
                return new Finding(ProductStatus.WARNING, Detail.of("detail.neon-close",
                        address.database(), String.valueOf(size * 100 / limit), readable(limit)));
            }
            Optional<String> version = flyway(s);
            return new Finding(ProductStatus.UP, version
                    .map(v -> Detail.of("detail.neon-ok", v, readable(size)))
                    .orElseGet(() -> Detail.of("detail.neon-size", readable(size))));
        } catch (SQLException e) {
            if (refused(e)) {
                // Ward lost its access; the project itself may be fine
                throw new IllegalStateException("Neon refused Ward's read-only user: wrong password, or the user was removed");
            }
            String message = clean(e, address);
            boolean quota = message.toLowerCase(Locale.ROOT).contains("exceeded")
                    && message.toLowerCase(Locale.ROOT).contains("quota");
            return new Finding(ProductStatus.DOWN, Detail.of(quota ? "detail.neon-quota" : "detail.neon-unreachable", message));
        }
    }

    // The branch's size: every database but the templates (Neon's limit counts them all)
    private static long size(Statement s) throws SQLException {
        try (ResultSet r = s.executeQuery("SELECT coalesce(sum(pg_database_size(datname)), 0) FROM pg_database "
                + "WHERE NOT datistemplate AND has_database_privilege(datname, 'CONNECT')")) {
            return r.next() ? r.getLong(1) : 0;
        }
    }

    // Neon's size limit for the branch, in bytes (its setting is in MB); 0 when there is none
    private static long limit(Statement s) throws SQLException {
        try (ResultSet r = s.executeQuery("SELECT current_setting('neon.max_cluster_size', true)")) {
            String value = r.next() ? r.getString(1) : null;
            if (value == null || value.isBlank()) {
                return 0;
            }
            try {
                long mb = Long.parseLong(value.strip());
                return mb > 0 ? mb * 1024 * 1024 : 0;
            } catch (NumberFormatException e) {
                return 0;
            }
        }
    }

    // The newest successful migration's version; empty without Flyway or without the right to read its table
    private static Optional<String> flyway(Statement s) {
        try (ResultSet r = s.executeQuery("SELECT version FROM flyway_schema_history WHERE success AND version IS NOT NULL "
                + "ORDER BY installed_rank DESC LIMIT 1")) {
            return r.next() ? Optional.ofNullable(r.getString(1)) : Optional.empty();
        } catch (SQLException e) {
            return Optional.empty();
        }
    }

    // "42 MB", "1.2 GB"
    static String readable(long bytes) {
        double mb = bytes / (1024.0 * 1024.0);
        if (mb < 1024) {
            return Math.round(mb) + " MB";
        }
        return String.format(Locale.ROOT, "%.1f GB", mb / 1024);
    }

    // "neondb · ward_reader · sa-east-1" (without the region when the host has none)
    private static String account(NeonAddress address) {
        return address.database() + " · " + address.user() + (address.region() == null ? "" : " · " + address.region());
    }

    // The first thing the user can do beyond reading, named; empty when it can only read
    static Optional<String> canWrite(Connection c) throws SQLException {
        try (Statement s = c.createStatement()) {
            try (ResultSet r = s.executeQuery(
                    "SELECT rolsuper, rolcreaterole, rolcreatedb, rolbypassrls FROM pg_roles WHERE rolname = current_user")) {
                if (r.next()) {
                    String[] names = {"superuser", "CREATEROLE", "CREATEDB", "BYPASSRLS"};
                    for (int i = 0; i < names.length; i++) {
                        if (r.getBoolean(i + 1)) {
                            return Optional.of(names[i]);
                        }
                    }
                }
            }
            Optional<String> found = first(s, "SELECT 'member of neon_superuser' FROM pg_roles r "
                    + "WHERE r.rolname = 'neon_superuser' AND pg_has_role(current_user, r.oid, 'member')");
            if (found.isEmpty()) {
                found = first(s, "SELECT 'CREATE on database ' || current_database() "
                        + "WHERE has_database_privilege(current_database(), 'CREATE')");
            }
            if (found.isEmpty()) {
                found = first(s, "SELECT 'CREATE on schema ' || n.nspname FROM pg_namespace n WHERE " + SYSTEM_SCHEMAS
                        + " AND has_schema_privilege(n.oid, 'CREATE') ORDER BY 1 LIMIT 1");
            }
            if (found.isEmpty()) {
                found = first(s, "SELECT p.priv || ' on ' || n.nspname || '.' || c.relname FROM pg_class c "
                        + "JOIN pg_namespace n ON n.oid = c.relnamespace "
                        + "CROSS JOIN (VALUES ('INSERT'), ('UPDATE'), ('DELETE'), ('TRUNCATE')) AS p(priv) "
                        + "WHERE c.relkind IN ('r', 'p', 'v', 'm', 'f') AND " + SYSTEM_SCHEMAS
                        + " AND has_table_privilege(c.oid, p.priv) ORDER BY n.nspname, c.relname LIMIT 1");
            }
            return found;
        }
    }

    private static Optional<String> first(Statement s, String sql) throws SQLException {
        try (ResultSet r = s.executeQuery(sql)) {
            return r.next() ? Optional.of(r.getString(1)) : Optional.empty();
        }
    }

    // wrong password or a user that does not exist (any more)
    static boolean refused(SQLException e) {
        return "28P01".equals(e.getSQLState()) || "28000".equals(e.getSQLState());
    }

    // Neon's message, never with the password in it
    static String clean(SQLException e, NeonAddress address) {
        String message = String.valueOf(e.getMessage());
        return address.password().isEmpty() ? message : message.replace(address.password(), "…");
    }
}
