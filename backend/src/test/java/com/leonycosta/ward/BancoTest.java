package com.leonycosta.ward;

import com.leonycosta.ward.support.IntegrationTest;
import com.leonycosta.ward.support.Resposta;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// A aplicação sobe com o banco criado pelo Flyway e a checagem de saúde responde sem login.
class BancoTest extends IntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DataSource dataSource;

    @Test
    void poolNaoSeguraConexoesParadas() {
        // Conexão aberta mantém o Neon acordado. Sem minimum-idle 0, o Hikari segura 10 conexões e ainda
        // renova as vencidas a cada 30 min: o banco do Ward nunca dormiria.
        HikariDataSource hikari = (HikariDataSource) dataSource;

        assertThat(hikari.getMinimumIdle()).isZero();
        assertThat(hikari.getMaximumPoolSize()).isEqualTo(5);
        assertThat(hikari.getIdleTimeout()).isEqualTo(60_000);
    }

    @Test
    void livenessRespondeSemLogin() {
        Resposta r = get("/actuator/health/liveness", null).esperar(200);
        assertThat(r.str("$.status")).isEqualTo("UP");
    }

    @Test
    void flywayCriaTodasAsTabelas() {
        List<String> tabelas = jdbc.queryForList(
                "select table_name from information_schema.tables where table_schema = 'public'", String.class);
        assertThat(tabelas).contains("usuario", "login_externo", "projeto", "parte", "evento_status",
                "canal_alerta", "spring_session", "spring_session_attributes");
    }
}
