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
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

// Neon, connected directly (ConnectionForm.DIRECT): Neon's API key cannot be made read-only, so Ward connects to the
// database itself with a Postgres user that can only read, created by the person with SQL (see the "How to get a key"
// steps). The credentials are a connection string (NeonAddress).
//
//   validate: the string is a Neon one (NeonAddress) → Ward connects → the user cannot write (canWrite): not a
//             superuser, no CREATEROLE / CREATEDB / BYPASSRLS / REPLICATION, a member of no role but the read-only
//             predefined ones (a role it can SET ROLE to is that role's power, even WITH INHERIT FALSE; neon_superuser
//             too), no CREATE on the database or a schema, no INSERT / UPDATE (on the table or a column), DELETE,
//             TRUNCATE or TRIGGER on a table, no USAGE / UPDATE on a sequence. The first power found is named, and the
//             string refused. The connection itself is read-only too (NeonAddress: readOnlyMode=always).
//   inspect:  the same pattern as Google and Cloudflare (Leony). Ward connects to the database, which is always a
//             product ("Neon Postgres"), and finds there what else the project uses (NeonProducts: Neon Auth by its
//             schema, the Data API by its extension). For each product:
//               layer 1, the provider: its component in the database's region on Neon's status page (NeonStatusPage):
//                        a disruption = down (for the database, Ward does not even connect); maintenance, degraded or a
//                        security event = a warning, unless layer 2 finds worse;
//               layer 2: canWrite runs again first (a user given more after it was saved is not read any more:
//                        "no access"); then the database has a state, its connection (it wakes a sleeping database: the project's schedule
//                        says how often): connected = up; unreachable or a quota that ran out = down, with Neon's words.
//                        The others have none: up while the database has them. Nothing else is read (no size, no
//                        Flyway version).
//             A wrong password or a removed user is Ward losing access, not the project breaking: inspect throws, and
//             the box says "no access". A failed migration is the app's code: it never changes the status.
//
// The password never leaves this class: not in a problem, an exception or a log (Neon's messages are cleaned of it).
@Component
public class NeonProvider implements Provider {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    // the predefined roles that only read: being a member of any other role is having its powers
    private static final String READ_ONLY_ROLES =
            "'pg_read_all_data', 'pg_read_all_settings', 'pg_read_all_stats', 'pg_stat_scan_tables', 'pg_monitor'";
    private static final String SYSTEM_SCHEMAS =
            "n.nspname NOT LIKE 'pg\\_%' AND n.nspname <> 'information_schema'";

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

    // What Ward watches at Neon (the Providers page): the catalog file
    @Override
    public Catalog catalog() {
        return NeonProducts.catalog();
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

        // layer 1 first: an outage of the database's component means Ward does not connect at all
        Optional<NeonStatusPage.Notice> databaseNotice = notice(NeonProducts.byKey(NeonProducts.DATABASE), address);
        boolean databaseOut = databaseNotice.isPresent() && databaseNotice.get().status() == ProductStatus.DOWN;

        // layer 2: the connection's state, and what else the database has (only known when it connects)
        Detail databaseDetail = null;
        String state = null;
        Set<String> found = new LinkedHashSet<>();
        if (!databaseOut) {
            try (Connection c = connector.open(address); Statement s = c.createStatement()) {
                s.execute("SET statement_timeout = '5s'");
                Optional<String> power = canWrite(c);
                if (power.isPresent()) {
                    throw new IllegalStateException("Ward's Neon user can do more than read (" + power.get()
                            + "): give it only reading, then check the connection again");
                }
                state = "connected";
                for (NeonProducts.Product product : NeonProducts.ALL) {
                    if (product.foundBy() != null && has(s, product.foundBy())) {
                        found.add(product.key());
                    }
                }
            } catch (SQLException e) {
                if (refused(e)) {
                    // Ward lost its access; the project itself may be fine
                    throw new IllegalStateException("Neon refused Ward's read-only user: wrong password, or the user was removed");
                }
                String message = clean(e, address);
                boolean quota = message.toLowerCase(Locale.ROOT).contains("exceeded")
                        && message.toLowerCase(Locale.ROOT).contains("quota");
                state = quota ? "quota-exceeded" : "unreachable";
                // Neon's own words, never with the password
                databaseDetail = Detail.of(quota ? "detail.neon-quota" : "detail.neon-unreachable", message);
            }
        }

        List<ProductReport> products = new ArrayList<>();
        for (NeonProducts.Product product : NeonProducts.ALL) {
            boolean database = product.key().equals(NeonProducts.DATABASE);
            if (!database && !found.contains(product.key())) {
                continue;
            }
            Optional<NeonStatusPage.Notice> notice = database ? databaseNotice : notice(product, address);
            if (notice.isPresent() && notice.get().status() == ProductStatus.DOWN) {
                products.add(new ProductReport(product.key(), product.name(), resources, ProductStatus.DOWN,
                        Detail.of("detail.provider-incident", notice.get().description())));
                continue;
            }
            ProductStatus status = ProductStatus.UP;
            Detail detail = null;
            if (database && product.hasState()) {
                ProductStatus known = product.states().get(state);
                status = known == null ? ProductStatus.UP : known;
                detail = status == ProductStatus.UP ? null : databaseDetail;
            }
            if (notice.isPresent() && status == ProductStatus.UP) {
                status = ProductStatus.WARNING;
                detail = Detail.of("detail.provider-notice", notice.get().description());
            }
            products.add(new ProductReport(product.key(), product.name(), resources, status, detail));
        }
        return new Inspection(products);
    }

    private Optional<NeonStatusPage.Notice> notice(NeonProducts.Product product, NeonAddress address) {
        return statusPage.notice(product.statusComponent(), address.region());
    }

    // whether a query returns a row (one the read-only user cannot run counts as no)
    private static boolean has(Statement s, String sql) {
        try (ResultSet r = s.executeQuery(sql)) {
            return r.next();
        } catch (SQLException e) {
            return false;
        }
    }

    // "neondb · ward_reader · sa-east-1" (without the region when the host has none)
    private static String account(NeonAddress address) {
        return address.database() + " · " + address.user() + (address.region() == null ? "" : " · " + address.region());
    }

    // The first thing the user can do beyond reading, named; empty when it can only read
    static Optional<String> canWrite(Connection c) throws SQLException {
        try (Statement s = c.createStatement()) {
            try (ResultSet r = s.executeQuery(
                    "SELECT rolsuper, rolcreaterole, rolcreatedb, rolbypassrls, rolreplication FROM pg_roles "
                            + "WHERE rolname = current_user")) {
                if (r.next()) {
                    String[] names = {"superuser", "CREATEROLE", "CREATEDB", "BYPASSRLS", "REPLICATION"};
                    for (int i = 0; i < names.length; i++) {
                        if (r.getBoolean(i + 1)) {
                            return Optional.of(names[i]);
                        }
                    }
                }
            }
            // MEMBER: any role it can become, directly or through others, whether it inherits it or not
            Optional<String> found = first(s, "SELECT 'member of ' || r.rolname FROM pg_roles r "
                    + "WHERE r.rolname <> current_user AND r.rolname NOT IN (" + READ_ONLY_ROLES + ") "
                    + "AND pg_has_role(current_user, r.oid, 'MEMBER') ORDER BY r.rolname = 'neon_superuser' DESC, 1 LIMIT 1");
            if (found.isEmpty()) {
                found = first(s, "SELECT 'CREATE on database ' || current_database() "
                        + "WHERE has_database_privilege(current_database(), 'CREATE')");
            }
            if (found.isEmpty()) {
                found = first(s, "SELECT 'CREATE on schema ' || n.nspname FROM pg_namespace n WHERE " + SYSTEM_SCHEMAS
                        + " AND has_schema_privilege(n.oid, 'CREATE') ORDER BY 1 LIMIT 1");
            }
            if (found.isEmpty()) {
                // INSERT and UPDATE can be given on a single column; has_any_column_privilege sees the table's too
                found = first(s, "SELECT p.priv || ' on ' || n.nspname || '.' || c.relname FROM pg_class c "
                        + "JOIN pg_namespace n ON n.oid = c.relnamespace "
                        + "CROSS JOIN (VALUES (1, 'INSERT'), (2, 'UPDATE'), (3, 'DELETE'), (4, 'TRUNCATE'), (5, 'TRIGGER')) "
                        + "AS p(o, priv) "
                        + "WHERE c.relkind IN ('r', 'p', 'v', 'm', 'f') AND " + SYSTEM_SCHEMAS
                        + " AND CASE WHEN p.priv IN ('INSERT', 'UPDATE') THEN has_any_column_privilege(c.oid, p.priv) "
                        + "ELSE has_table_privilege(c.oid, p.priv) END ORDER BY n.nspname, c.relname, p.o LIMIT 1");
            }
            if (found.isEmpty()) {
                // nextval and setval change a sequence
                found = first(s, "SELECT p.priv || ' on ' || n.nspname || '.' || c.relname FROM pg_class c "
                        + "JOIN pg_namespace n ON n.oid = c.relnamespace "
                        + "CROSS JOIN (VALUES (1, 'USAGE'), (2, 'UPDATE')) AS p(o, priv) "
                        + "WHERE c.relkind = 'S' AND " + SYSTEM_SCHEMAS
                        + " AND has_sequence_privilege(c.oid, p.priv) ORDER BY n.nspname, c.relname, p.o LIMIT 1");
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
