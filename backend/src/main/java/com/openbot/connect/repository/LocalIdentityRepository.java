package com.openbot.connect.repository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Set;
import java.util.UUID;

import com.openbot.connect.domain.LocalIdentityRecord;
import com.openbot.common.persistence.SqliteConnections;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

@Repository
public class LocalIdentityRepository {

    private static final String ID = "local";
    private static final String SCHEMA = """
            CREATE TABLE IF NOT EXISTS local_identity (
              id TEXT PRIMARY KEY,
              owner_id TEXT NOT NULL UNIQUE,
              composio_user_id TEXT NOT NULL UNIQUE,
              composio_session_id TEXT,
              composio_mcp_url TEXT,
              composio_mcp_type TEXT,
              created_at INTEGER NOT NULL,
              updated_at INTEGER NOT NULL
            );
            """;

    private final String databaseUrl;

    public LocalIdentityRepository(
            @Value("${openbot.database-file:${user.home}/.openbot/openbot.db}") String databaseFile
    ) {
        Path file = Path.of(databaseFile).toAbsolutePath().normalize();
        try {
            Path parent = file.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            databaseUrl = "jdbc:sqlite:" + file;
            initialize();
            tightenPermissions(file);
        } catch (IOException | SQLException exception) {
            throw new IllegalStateException("无法初始化 OpenBot 本机身份", exception);
        }
    }

    public synchronized LocalIdentityRecord getOrCreate() {
        LocalIdentityRecord existing = find();
        if (existing != null) {
            return existing;
        }
        long now = System.currentTimeMillis();
        String suffix = UUID.randomUUID().toString();
        LocalIdentityRecord created = new LocalIdentityRecord(
                ID,
                "openbot_owner_" + suffix,
                "openbot_" + suffix,
                null,
                null,
                null,
                now,
                now
        );
        String sql = """
                INSERT INTO local_identity
                  (id, owner_id, composio_user_id, composio_session_id, composio_mcp_url,
                   composio_mcp_type, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, created.getId());
            statement.setString(2, created.getOwnerId());
            statement.setString(3, created.getComposioUserId());
            statement.setString(4, created.getComposioSessionId());
            statement.setString(5, created.getComposioMcpUrl());
            statement.setString(6, created.getComposioMcpType());
            statement.setLong(7, created.getCreatedAt());
            statement.setLong(8, created.getUpdatedAt());
            statement.executeUpdate();
            return created;
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public synchronized LocalIdentityRecord updateComposioUser(String composioUserId) {
        LocalIdentityRecord current = getOrCreate();
        String sql = "UPDATE local_identity SET composio_user_id = ?, composio_session_id = NULL, "
                + "composio_mcp_url = NULL, composio_mcp_type = NULL, updated_at = ? WHERE id = ?";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, composioUserId);
            statement.setLong(2, System.currentTimeMillis());
            statement.setString(3, ID);
            statement.executeUpdate();
            current.setComposioUserId(composioUserId);
            current.setComposioSessionId(null);
            current.setComposioMcpUrl(null);
            current.setComposioMcpType(null);
            current.setUpdatedAt(System.currentTimeMillis());
            return current;
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public synchronized LocalIdentityRecord updateSession(
            String sessionId,
            String mcpUrl,
            String mcpType
    ) {
        getOrCreate();
        String sql = "UPDATE local_identity SET composio_session_id = ?, composio_mcp_url = ?, "
                + "composio_mcp_type = ?, updated_at = ? WHERE id = ?";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, sessionId);
            statement.setString(2, mcpUrl);
            statement.setString(3, mcpType);
            statement.setLong(4, System.currentTimeMillis());
            statement.setString(5, ID);
            statement.executeUpdate();
            return find();
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public synchronized void clearSession() {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE local_identity SET composio_session_id = NULL, composio_mcp_url = NULL, "
                             + "composio_mcp_type = NULL, updated_at = ? WHERE id = ?")) {
            statement.setLong(1, System.currentTimeMillis());
            statement.setString(2, ID);
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    private LocalIdentityRecord find() {
        String sql = "SELECT id, owner_id, composio_user_id, composio_session_id, composio_mcp_url, "
                + "composio_mcp_type, created_at, updated_at FROM local_identity WHERE id = ?";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, ID);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? read(row) : null;
            }
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    private void initialize() throws SQLException {
        SqliteConnections.enableWal(databaseUrl);
        try (Connection connection = open(); Statement statement = connection.createStatement()) {
            statement.execute(SCHEMA);
        }
    }

    private Connection open() throws SQLException {
        return SqliteConnections.open(databaseUrl);
    }

    private LocalIdentityRecord read(ResultSet row) throws SQLException {
        return new LocalIdentityRecord(
                row.getString("id"),
                row.getString("owner_id"),
                row.getString("composio_user_id"),
                row.getString("composio_session_id"),
                row.getString("composio_mcp_url"),
                row.getString("composio_mcp_type"),
                row.getLong("created_at"),
                row.getLong("updated_at")
        );
    }

    private void tightenPermissions(Path file) {
        try {
            Files.setPosixFilePermissions(file, Set.of(
                    PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE
            ));
        } catch (IOException | UnsupportedOperationException ignored) {
            // Windows and non-POSIX filesystems do not expose Unix file modes.
        }
    }

    private IllegalStateException databaseFailure(SQLException exception) {
        return new IllegalStateException("无法访问 OpenBot 本机身份：" + exception.getMessage(), exception);
    }
}
