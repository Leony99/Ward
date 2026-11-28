package com.leonycosta.ward.provider.neon;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// The connection string a person pastes for Neon: what Ward takes from it, and what it refuses before connecting.
class NeonAddressTest {

    @Test
    void parsesADirectAndAPooledHost() {
        NeonAddress direct = NeonAddress.parse("postgresql://ward_reader:s3cret@ep-cool-1.sa-east-1.aws.neon.tech/neondb").orElseThrow();
        assertThat(direct.host()).isEqualTo("ep-cool-1.sa-east-1.aws.neon.tech");
        assertThat(direct.port()).isEqualTo(5432);
        assertThat(direct.database()).isEqualTo("neondb");
        assertThat(direct.user()).isEqualTo("ward_reader");
        assertThat(direct.password()).isEqualTo("s3cret");
        assertThat(direct.region()).isEqualTo("sa-east-1");

        NeonAddress pooled = NeonAddress.parse("postgres://ward_reader:s3cret@ep-cool-1-pooler.sa-east-1.aws.neon.tech:5432/neondb?sslmode=require").orElseThrow();
        assertThat(pooled.region()).isEqualTo("sa-east-1");

        NeonAddress azure = NeonAddress.parse("postgresql://u:p@ep-x.eastus2.azure.neon.tech/db").orElseThrow();
        assertThat(azure.region()).isEqualTo("azure-eastus2");
    }

    @Test
    void percentEncodedPasswordsAreDecoded() {
        NeonAddress a = NeonAddress.parse("postgresql://ward_reader:a%40b%2Fc@ep-x.sa-east-1.aws.neon.tech/neondb").orElseThrow();

        assertThat(a.password()).isEqualTo("a@b/c");
    }

    @Test
    void notAConnection() {
        for (String text : new String[]{"hello", "", "mysql://u:p@ep-x.sa-east-1.aws.neon.tech/db",
                "postgresql://u@ep-x.sa-east-1.aws.neon.tech/db", "postgresql://u:p@ep-x.sa-east-1.aws.neon.tech/",
                "postgresql://:p@ep-x.sa-east-1.aws.neon.tech/db"}) {
            assertThat(NeonAddress.problem(text)).as(text).contains("key.neon-not-a-connection");
            assertThat(NeonAddress.parse(text)).as(text).isEmpty();
        }
    }

    @Test
    void onlyNeonHostsAndPort5432() {
        for (String text : new String[]{"postgresql://u:p@evil.example.com/db",
                "postgresql://u:p@ep-x.neon.tech.evil.com/db",
                "postgresql://u:p@ep-x.sa-east-1.aws.neon.tech:6543/db",
                "postgresql://u:p@neon.tech/db",
                "postgresql://u:p@127.0.0.1/db"}) {
            assertThat(NeonAddress.problem(text)).as(text).contains("key.neon-not-neon");
            assertThat(NeonAddress.parse(text)).as(text).isEmpty();
        }
        assertThat(NeonAddress.problem("postgresql://u:p@ep-x.sa-east-1.aws.neon.tech/db")).isEmpty();
    }

    @Test
    void wardsOwnUrlIgnoresPastedParameters() {
        NeonAddress a = NeonAddress.parse("postgresql://u:p@ep-x.sa-east-1.aws.neon.tech/neondb"
                + "?sslmode=disable&socketFactory=org.springframework.context.support.ClassPathXmlApplicationContext"
                + "&socketFactoryArg=http://evil/x.xml").orElseThrow();

        String url = a.jdbcUrl();
        assertThat(url).startsWith("jdbc:postgresql://ep-x.sa-east-1.aws.neon.tech:5432/neondb?");
        assertThat(url).contains("sslmode=verify-full", "sslfactory=org.postgresql.ssl.DefaultJavaSSLFactory",
                "connectTimeout=10", "loginTimeout=10", "socketTimeout=15", "readOnly=true",
                // read-only even outside a transaction: every statement is sent inside BEGIN READ ONLY
                "readOnlyMode=always");
        assertThat(url).doesNotContain("socketFactory=", "disable", "evil", "p@");
    }

    // A database name with an encoded "?" or "&" must not add parameters to Ward's URL (another host, port or no TLS)
    @Test
    void aDatabaseOrUserNameCannotCarryParameters() throws Exception {
        for (String text : new String[]{
                "postgresql://u:p@ep-x.sa-east-1.aws.neon.tech/neondb%3FPGHOST%3D10.0.0.5%26PGPORT%3D6379%26sslmode%3Ddisable%26x%3D",
                "postgresql://u:p@ep-x.sa-east-1.aws.neon.tech/neondb%26sslmode%3Ddisable",
                "postgresql://u:p@ep-x.sa-east-1.aws.neon.tech/neon%2Fdb",
                "postgresql://u:p@ep-x.sa-east-1.aws.neon.tech/neon%20db",
                "postgresql://u%3Fx%3Dy:p@ep-x.sa-east-1.aws.neon.tech/neondb"}) {
            assertThat(NeonAddress.problem(text)).as(text).contains("key.neon-not-a-connection");
            assertThat(NeonAddress.parse(text)).as(text).isEmpty();
        }

        // and what Ward builds is read by the driver as Neon's host, port 5432 and verified TLS
        NeonAddress a = NeonAddress.parse("postgresql://ward_reader:p@ep-x.sa-east-1.aws.neon.tech/my_db-1").orElseThrow();
        java.util.Properties read = org.postgresql.Driver.parseURL(a.jdbcUrl(), new java.util.Properties());
        assertThat(read.getProperty("PGHOST")).isEqualTo("ep-x.sa-east-1.aws.neon.tech");
        assertThat(read.getProperty("PGPORT")).isEqualTo("5432");
        assertThat(read.getProperty("PGDBNAME")).isEqualTo("my_db-1");
        assertThat(read.getProperty("sslmode")).isEqualTo("verify-full");
    }

    @Test
    void toStringHidesThePassword() {
        NeonAddress a = NeonAddress.parse("postgresql://ward_reader:s3cret@ep-x.sa-east-1.aws.neon.tech/neondb").orElseThrow();

        assertThat(a.toString()).doesNotContain("s3cret").contains("ward_reader", "neondb");
    }
}
