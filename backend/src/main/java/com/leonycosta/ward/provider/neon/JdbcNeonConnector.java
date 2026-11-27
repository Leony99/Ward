package com.leonycosta.ward.provider.neon;

import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

// The real connection: Ward's own JDBC URL (NeonAddress.jdbcUrl: verified TLS, short timeouts, read-only), with the
// user and password as properties so they are never part of a URL that could end up in a message.
@Component
class JdbcNeonConnector implements NeonConnector {

    @Override
    public Connection open(NeonAddress address) throws SQLException {
        Properties login = new Properties();
        login.setProperty("user", address.user());
        login.setProperty("password", address.password());
        return DriverManager.getConnection(address.jdbcUrl(), login);
    }
}
