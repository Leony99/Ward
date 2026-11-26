package com.leonycosta.ward;

import com.leonycosta.ward.support.ApiResponse;
import com.leonycosta.ward.support.IntegrationTest;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// The application starts with the database created by Flyway, and the health check answers without login.
class DatabaseTest extends IntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DataSource dataSource;

    @Test
    void poolDoesNotHoldIdleConnections() {
        // An open connection keeps Neon awake. Without minimum-idle 0, Hikari holds 10 connections and still
        // renews expired ones every 30 min: Ward's database would never sleep.
        HikariDataSource hikari = (HikariDataSource) dataSource;

        assertThat(hikari.getMinimumIdle()).isZero();
        assertThat(hikari.getMaximumPoolSize()).isEqualTo(5);
        assertThat(hikari.getIdleTimeout()).isEqualTo(60_000);
    }

    @Test
    void livenessAnswersWithoutLogin() {
        ApiResponse r = get("/actuator/health/liveness", null).expect(200);
        assertThat(r.str("$.status")).isEqualTo("UP");
    }

    @Test
    void flywayCreatesAllTables() {
        List<String> tables = jdbc.queryForList(
                "select table_name from information_schema.tables where table_schema = 'public'", String.class);
        assertThat(tables).contains("users", "external_login", "project", "project_provider", "provider_product",
                "status_event", "alert_channel", "spring_session", "spring_session_attributes");
        assertThat(tables).doesNotContain("component");
    }
}
