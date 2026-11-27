package com.leonycosta.ward.provider.neon;

import java.sql.Connection;
import java.sql.SQLException;

// Opens a connection to a Neon database (JdbcNeonConnector). A seam for the tests, which point it at a local Postgres.
public interface NeonConnector {

    Connection open(NeonAddress address) throws SQLException;
}
