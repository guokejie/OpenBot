package com.openbot.common.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SqliteConnectionsTest {

    @TempDir
    Path temp;

    @Test
    void opensConcurrentConnectionsWithoutBlockingTheRequestPool() throws Exception {
        String databaseUrl = "jdbc:sqlite:" + temp.resolve("concurrent.db");
        SqliteConnections.enableWal(databaseUrl);
        ExecutorService executor = Executors.newFixedThreadPool(16);
        List<Future<Boolean>> results = new ArrayList<>();
        try {
            for (int index = 0; index < 64; index++) {
                results.add(executor.submit(() -> {
                    try (Connection connection = SqliteConnections.open(databaseUrl);
                         Statement statement = connection.createStatement();
                         ResultSet row = statement.executeQuery("SELECT 1")) {
                        return row.next() && row.getInt(1) == 1;
                    }
                }));
            }
            for (Future<Boolean> result : results) {
                assertThat(result.get(20, TimeUnit.SECONDS)).isTrue();
            }
        } finally {
            executor.shutdownNow();
        }
    }
}
