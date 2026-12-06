package com.openbot.common.persistence;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

public final class SqliteConnections {

    private static final Map<String, HikariDataSource> POOLS = new ConcurrentHashMap<>();

    private SqliteConnections() {
    }

    public static Connection open(String databaseUrl) throws SQLException {
        Connection connection = pool(databaseUrl).getConnection();
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA busy_timeout = 5000");
        } catch (SQLException exception) {
            connection.close();
            throw exception;
        }
        return connection;
    }

    public static void enableWal(String databaseUrl) throws SQLException {
        try (Connection connection = DriverManager.getConnection(databaseUrl);
             Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA busy_timeout = 5000");
            statement.execute("PRAGMA journal_mode = WAL");
        }
    }

    private static HikariDataSource pool(String databaseUrl) {
        return POOLS.computeIfAbsent(databaseUrl, url -> {
            HikariConfig config = new HikariConfig();
            config.setJdbcUrl(url);
            config.setPoolName("openbot-sqlite");
            config.setMinimumIdle(1);
            config.setMaximumPoolSize(4);
            config.setConnectionTimeout(5_000);
            config.setValidationTimeout(2_000);
            config.setIdleTimeout(60_000);
            config.setMaxLifetime(0);
            config.setAutoCommit(true);
            return new HikariDataSource(config);
        });
    }
}
