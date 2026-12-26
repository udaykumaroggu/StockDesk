package com.stockdesk;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;

final class Db {
    private final String url;

    Db(Path file) {
        this.url = "jdbc:sqlite:" + file.toAbsolutePath();
    }

    Connection connect() throws SQLException {
        Connection connection = DriverManager.getConnection(url);
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            statement.execute("PRAGMA busy_timeout = 5000");
        } catch (SQLException ex) {
            connection.close();
            throw ex;
        }
        return connection;
    }

    void initialize(boolean seed) throws SQLException, IOException {
        try (Connection connection = connect()) {
            int version;
            try (Statement statement = connection.createStatement();
                 ResultSet result = statement.executeQuery("PRAGMA user_version")) {
                result.next();
                version = result.getInt(1);
            }
            if (version == 1) return;
            if (version != 0) throw new SQLException("Unsupported database version: " + version);
            connection.setAutoCommit(false);
            try {
                executeScript(connection, "/sql/schema.sql");
                if (seed) executeScript(connection, "/sql/seed.sql");
                try (Statement statement = connection.createStatement()) {
                    statement.execute("PRAGMA user_version = 1");
                }
                connection.commit();
            } catch (SQLException | IOException | RuntimeException ex) {
                rollback(connection, ex);
                throw ex;
            }
        }
    }

    private void executeScript(Connection connection, String resource) throws IOException, SQLException {
        String script;
        try (InputStream stream = Db.class.getResourceAsStream(resource)) {
            if (stream == null) throw new IOException("Missing resource: " + resource);
            script = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        // These bundled scripts contain no semicolons inside string literals.
        script = script.replaceAll("(?m)^\\s*--[^\\r\\n]*", "");
        try (Statement statement = connection.createStatement()) {
            for (String sql : script.split(";")) {
                if (!sql.isBlank()) statement.execute(sql.trim());
            }
        }
    }

    static void rollback(Connection connection, Throwable original) {
        try {
            connection.rollback();
        } catch (SQLException rollbackFailure) {
            original.addSuppressed(rollbackFailure);
        }
    }

    static Db open(Path file) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        return new Db(file);
    }
}
