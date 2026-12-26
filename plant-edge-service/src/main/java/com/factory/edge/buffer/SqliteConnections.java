package com.factory.edge.buffer;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

final class SqliteConnections {

    private SqliteConnections() {}

    static Connection open(Path dbPath) throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite:" + dbPath.toAbsolutePath());
        try {
            applyPragmas(connection);
            return connection;
        } catch (RuntimeException ex) {
            try {
                connection.close();
            } catch (SQLException closeEx) {
                ex.addSuppressed(closeEx);
            }
            throw ex;
        }
    }

    private static void applyPragmas(Connection connection) throws SQLException {
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("PRAGMA busy_timeout=5000");
            expectPragmaInt(stmt, "busy_timeout", 5000);
            stmt.execute("PRAGMA journal_mode=WAL");
            expectPragmaString(stmt, "journal_mode", "wal");
            stmt.execute("PRAGMA synchronous=FULL");
            expectPragmaInt(stmt, "synchronous", 2);
        }
    }

    private static void expectPragmaInt(Statement stmt, String pragma, int expected) throws SQLException {
        try (ResultSet rs = stmt.executeQuery("PRAGMA " + pragma)) {
            if (!rs.next() || rs.getInt(1) != expected) {
                throw new IllegalStateException("PRAGMA " + pragma + " read-back mismatch");
            }
        }
    }

    private static void expectPragmaString(Statement stmt, String pragma, String expectedLower) throws SQLException {
        try (ResultSet rs = stmt.executeQuery("PRAGMA " + pragma)) {
            if (!rs.next()) {
                throw new IllegalStateException("PRAGMA " + pragma + " read-back missing");
            }
            String value = rs.getString(1);
            if (value == null || !value.equalsIgnoreCase(expectedLower)) {
                throw new IllegalStateException("PRAGMA " + pragma + " read-back mismatch");
            }
        }
    }
}