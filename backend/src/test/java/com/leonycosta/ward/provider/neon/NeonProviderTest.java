package com.leonycosta.ward.provider.neon;

import com.leonycosta.ward.provider.Detail;
import com.leonycosta.ward.provider.ProductReport;
import com.leonycosta.ward.provider.ProductStatus;
import com.leonycosta.ward.provider.ProviderConnection;
import com.leonycosta.ward.provider.Validation;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// The Neon provider against a real Postgres (Testcontainers): the connection strings name Neon hosts, and the test's
// connector sends them to the container instead, with the string's user, password and database. Neon's own errors
// (a quota, a disabled endpoint) are thrown by the connector.
class NeonProviderTest {

    static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres:18");

    static final String READER = "postgresql://ward_reader:reader-pw@ep-cool-1.sa-east-1.aws.neon.tech/test";

    private final AtomicInteger opened = new AtomicInteger();
    // when set, the connector throws it instead of connecting (Neon's own refusals)
    private volatile SQLException neonSays;
    private NeonProvider provider;
    private NeonConnector toContainer;
    private MockWebServer page;

    @BeforeAll
    static void startDatabase() throws SQLException {
        DB.start();
        try (Connection c = DriverManager.getConnection(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
             Statement s = c.createStatement()) {
            s.execute("CREATE TABLE flyway_schema_history (installed_rank int PRIMARY KEY, version text, success boolean)");
            s.execute("INSERT INTO flyway_schema_history VALUES (1, '1', true), (2, '2', true)");
            s.execute("CREATE TABLE orders (id int)");
            s.execute("CREATE ROLE ward_reader LOGIN PASSWORD 'reader-pw'");
            s.execute("GRANT SELECT ON flyway_schema_history TO ward_reader");
            s.execute("CREATE ROLE writer LOGIN PASSWORD 'writer-pw'");
            s.execute("GRANT SELECT ON flyway_schema_history TO writer");
            s.execute("GRANT INSERT ON orders TO writer");
            s.execute("CREATE ROLE maker LOGIN CREATEDB PASSWORD 'maker-pw'");
            s.execute("CREATE ROLE owner LOGIN SUPERUSER PASSWORD 'owner-pw'");
            s.execute("CREATE ROLE no_flyway LOGIN PASSWORD 'no-flyway-pw'");
        }
    }

    @AfterAll
    static void stopDatabase() {
        DB.stop();
    }

    @BeforeEach
    void setUp() {
        toContainer = address -> {
            opened.incrementAndGet();
            if (neonSays != null) {
                throw neonSays;
            }
            Properties login = new Properties();
            login.setProperty("user", address.user());
            login.setProperty("password", address.password());
            return DriverManager.getConnection("jdbc:postgresql://" + DB.getHost() + ":" + DB.getMappedPort(5432)
                    + "/" + address.database(), login);
        };
        NeonStatusPage noPage = new NeonStatusPage("http://127.0.0.1:9/none", RestClient.builder().build(), Clock.systemUTC());
        provider = new NeonProvider(toContainer, noPage);
    }

    @AfterEach
    void tearDown() throws SQLException {
        if (page != null) {
            page.close();
        }
        superuser("ALTER ROLE ward_reader RESET neon.max_cluster_size");
        superuser("DELETE FROM flyway_schema_history WHERE installed_rank > 2");
    }

    private static void superuser(String sql) throws SQLException {
        try (Connection c = DriverManager.getConnection(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
             Statement s = c.createStatement()) {
            s.execute(sql);
        }
    }

    // the size Ward measures: every database of the branch (here, of the container) but the templates
    private static long sizeInBytes() throws SQLException {
        try (Connection c = DriverManager.getConnection(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
             Statement s = c.createStatement();
             var r = s.executeQuery("SELECT sum(pg_database_size(datname)) FROM pg_database WHERE NOT datistemplate")) {
            r.next();
            return r.getLong(1);
        }
    }

    // the provider with a fake status page whose "Database Connectivity" in AWS sa-east-1 has this code and status
    private void withStatusPage(int code, String status) throws Exception {
        page = new MockWebServer();
        page.enqueue(new MockResponse.Builder().addHeader("Content-Type", "application/json")
                .body("{\"result\":{\"status\":[{\"name\":\"Database Connectivity\",\"containers\":[{\"name\":"
                        + "\"AWS sa-east-1\",\"status_code\":" + code + ",\"status\":\"" + status + "\"}]}]}}").build());
        page.start();
        provider = new NeonProvider(toContainer,
                new NeonStatusPage(page.url("/status").toString(), RestClient.builder().build(), Clock.systemUTC()));
    }

    private ProductReport inspect(String credentials) {
        List<ProductReport> products = provider.inspect(
                new ProviderConnection(UUID.randomUUID(), UUID.randomUUID(), "neon", credentials)).products();
        assertThat(products).hasSize(1);
        return products.getFirst();
    }

    private static List<String> codes(Validation v) {
        return v.problems().stream().map(Detail::code).toList();
    }

    private static String as(String user, String password) {
        return "postgresql://" + user + ":" + password + "@ep-cool-1.sa-east-1.aws.neon.tech/test";
    }

    // ------------------------------------------------------------------ the connection string

    @Test
    void itIsADirectConnectionWithNothingToTick() {
        assertThat(provider.key()).isEqualTo("neon");
        assertThat(provider.name()).isEqualTo("Neon");
        assertThat(provider.connectionForm()).isEqualTo(com.leonycosta.ward.provider.ConnectionForm.DIRECT);
        assertThat(provider.needsCredentials()).isTrue();
        assertThat(provider.choosesResources()).isFalse();
    }

    @Test
    void aReadOnlyUserIsValidWithDatabaseUserAndRegion() {
        Validation v = provider.validate(READER);

        assertThat(v.problems()).isEmpty();
        assertThat(v.account()).isEqualTo("test · ward_reader · sa-east-1");
    }

    @Test
    void aWrongPasswordIsRefused() {
        assertThat(codes(provider.validate(as("ward_reader", "wrong")))).containsExactly("key.neon-refused");
    }

    @Test
    void aUserThatCanWriteIsRefusedNamingWhat() {
        assertThat(provider.validate(as("writer", "writer-pw")).problems())
                .containsExactly(Detail.of("key.neon-can-write", "INSERT on public.orders"));
        assertThat(provider.validate(as("maker", "maker-pw")).problems())
                .containsExactly(Detail.of("key.neon-can-write", "CREATEDB"));
        assertThat(provider.validate(as("owner", "owner-pw")).problems())
                .containsExactly(Detail.of("key.neon-can-write", "superuser"));
    }

    @Test
    void notNeonIsRefusedWithoutConnecting() {
        assertThat(codes(provider.validate("postgresql://ward_reader:reader-pw@db.example.com/test")))
                .containsExactly("key.neon-not-neon");
        assertThat(codes(provider.validate("not a connection"))).containsExactly("key.neon-not-a-connection");
        assertThat(opened.get()).isZero();
    }

    @Test
    void anUnreachableDatabaseSaysWhy() {
        neonSays = new SQLException("Connection to ep-cool-1.sa-east-1.aws.neon.tech:5432 refused", "08001");

        assertThat(provider.validate(READER).problems()).containsExactly(
                Detail.of("key.neon-unreachable", "Connection to ep-cool-1.sa-east-1.aws.neon.tech:5432 refused"));
    }

    @Test
    void thePasswordNeverShows() {
        // a refusal whose message would repeat the password is cleaned before it is shown
        neonSays = new SQLException("bad thing with reader-pw inside", "08001");
        Validation unreachable = provider.validate(READER);
        neonSays = null;

        for (Validation v : List.of(unreachable, provider.validate(as("ward_reader", "wrong-pw")),
                provider.validate(as("writer", "writer-pw")))) {
            assertThat(v.toString()).doesNotContain("reader-pw", "wrong-pw", "writer-pw");
        }
    }

    // ------------------------------------------------------------------ the check (layers 1 and 2)

    @Test
    void aHealthyDatabaseIsUpWithFlywayAndSize() {
        ProductReport r = inspect(READER);

        assertThat(r.product()).isEqualTo("postgres");
        assertThat(r.name()).isEqualTo("Neon Postgres");
        assertThat(r.resources()).containsExactly("test");
        assertThat(r.status()).isEqualTo(ProductStatus.UP);
        assertThat(r.detail().code()).isEqualTo("detail.neon-ok");
        assertThat(r.detail().args().get(0)).isEqualTo("2");
        assertThat(r.detail().args().get(1)).matches("\\d+ MB");
    }

    @Test
    void withoutFlywayOnlyTheSize() {
        ProductReport r = inspect(as("no_flyway", "no-flyway-pw"));

        assertThat(r.status()).isEqualTo(ProductStatus.UP);
        assertThat(r.detail().code()).isEqualTo("detail.neon-size");
    }

    @Test
    void aFailedMigrationDoesNotChangeTheStatus() throws SQLException {
        superuser("INSERT INTO flyway_schema_history VALUES (3, '3', false)");

        ProductReport r = inspect(READER);

        assertThat(r.status()).isEqualTo(ProductStatus.UP);
        assertThat(r.detail().args().get(0)).isEqualTo("2");
    }

    @Test
    void fullIsDownAndCloseIsAWarning() throws SQLException {
        long mb = sizeInBytes() / (1024 * 1024);

        superuser("ALTER ROLE ward_reader SET neon.max_cluster_size = '" + mb + "'");
        ProductReport full = inspect(READER);
        assertThat(full.status()).isEqualTo(ProductStatus.DOWN);
        assertThat(full.detail().code()).isEqualTo("detail.neon-full");

        superuser("ALTER ROLE ward_reader SET neon.max_cluster_size = '" + (mb * 100 / 90 + 1) + "'");
        ProductReport close = inspect(READER);
        assertThat(close.status()).isEqualTo(ProductStatus.WARNING);
        assertThat(close.detail().code()).isEqualTo("detail.neon-close");

        superuser("ALTER ROLE ward_reader SET neon.max_cluster_size = '-1'");
        assertThat(inspect(READER).status()).isEqualTo(ProductStatus.UP);
    }

    @Test
    void cannotConnectIsDown() {
        neonSays = new SQLException("Connection to ep-cool-1.sa-east-1.aws.neon.tech:5432 refused", "08001");

        ProductReport r = inspect(READER);

        assertThat(r.status()).isEqualTo(ProductStatus.DOWN);
        assertThat(r.detail()).isEqualTo(Detail.of("detail.neon-unreachable",
                "Connection to ep-cool-1.sa-east-1.aws.neon.tech:5432 refused"));
    }

    @Test
    void aQuotaIsDownWithNeonsWords() {
        neonSays = new SQLException("ERROR: Your account or project has exceeded the compute time quota", "XX000");

        ProductReport r = inspect(READER);

        assertThat(r.status()).isEqualTo(ProductStatus.DOWN);
        assertThat(r.detail()).isEqualTo(Detail.of("detail.neon-quota",
                "ERROR: Your account or project has exceeded the compute time quota"));
    }

    @Test
    void aRefusedPasswordMakesTheProviderUnreadable() {
        assertThatThrownBy(() -> inspect(as("ward_reader", "wrong-pw")))
                .hasMessageContaining("refused")
                .hasMessageNotContaining("wrong-pw");
    }

    @Test
    void layer1DownSkipsTheConnection() throws Exception {
        withStatusPage(500, "Service Disruption");

        ProductReport r = inspect(READER);

        assertThat(r.status()).isEqualTo(ProductStatus.DOWN);
        assertThat(r.detail()).isEqualTo(Detail.of("detail.provider-incident",
                "Database Connectivity (AWS sa-east-1): Service Disruption"));
        assertThat(opened.get()).isZero();
    }

    @Test
    void layer1WarningKeepsLayer2() throws Exception {
        withStatusPage(300, "Degraded Performance");

        ProductReport r = inspect(READER);
        assertThat(r.status()).isEqualTo(ProductStatus.WARNING);
        assertThat(r.detail()).isEqualTo(Detail.of("detail.provider-notice",
                "Database Connectivity (AWS sa-east-1): Degraded Performance"));

        // a red from layer 2 wins over the notice (the page is cached for a minute)
        neonSays = new SQLException("Connection refused", "08001");
        assertThat(inspect(READER).status()).isEqualTo(ProductStatus.DOWN);
    }
}
