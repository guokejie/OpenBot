package com.openbot.bot.repository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.bot.domain.BotException;
import com.openbot.bot.domain.BotRecord;
import com.openbot.common.validation.DomainValidation;
import com.openbot.common.persistence.SqliteConnections;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

@Repository
public class BotRepository {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<Map<String, String>> SCOPES_TYPE = new TypeReference<>() {
    };
    private static final String SCHEMA = """
            CREATE TABLE IF NOT EXISTS bots (
              id TEXT PRIMARY KEY,
              name TEXT NOT NULL,
              description TEXT NOT NULL DEFAULT '',
              soul TEXT NOT NULL DEFAULT '',
              avatar TEXT NOT NULL,
              color TEXT NOT NULL,
              ai_provider_id TEXT,
              ai_model TEXT,
              pinned INTEGER NOT NULL DEFAULT 0,
              connected_apps_enabled INTEGER NOT NULL DEFAULT 0,
              connector_scopes TEXT NOT NULL DEFAULT '{}',
              created_at INTEGER NOT NULL,
              updated_at INTEGER NOT NULL
            );
            """;

    private final String databaseUrl;

    public BotRepository(@Value("${openbot.database-file:${user.home}/.openbot/openbot.db}") String databaseFile) {
        Path file = Path.of(databaseFile).toAbsolutePath().normalize();
        try {
            Path parent = file.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            this.databaseUrl = "jdbc:sqlite:" + file;
            initialize();
            tightenPermissions(file);
        } catch (IOException | SQLException exception) {
            throw new IllegalStateException("无法初始化 OpenBot 数据库", exception);
        }
    }

    public List<BotRecord> findAll() {
        String sql = "SELECT id, name, description, soul, avatar, color, ai_provider_id, ai_model, pinned, "
                + "connected_apps_enabled, connector_scopes, created_at, updated_at, c.bot_id IS NOT NULL AS coordinator "
                + "FROM bots LEFT JOIN bot_coordinator c ON c.bot_id = bots.id ORDER BY pinned DESC, created_at, id";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {
            List<BotRecord> bots = new ArrayList<>();
            while (rows.next()) {
                bots.add(read(rows));
            }
            return bots;
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public Optional<BotRecord> find(String id) {
        String sql = "SELECT id, name, description, soul, avatar, color, ai_provider_id, ai_model, pinned, "
                + "connected_apps_enabled, connector_scopes, created_at, updated_at, c.bot_id IS NOT NULL AS coordinator "
                + "FROM bots LEFT JOIN bot_coordinator c ON c.bot_id = bots.id WHERE id = ?";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? Optional.of(read(rows)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public BotRecord create(BotRecord bot) {
        DomainValidation.validate(bot);
        String sql = "INSERT INTO bots "
                + "(id, name, description, soul, avatar, color, ai_provider_id, ai_model, pinned, "
                + "connected_apps_enabled, connector_scopes, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, bot.getId());
            statement.setString(2, bot.getName());
            statement.setString(3, bot.getDescription());
            statement.setString(4, bot.getSoul());
            statement.setString(5, bot.getAvatar());
            statement.setString(6, bot.getColor());
            statement.setString(7, bot.getAiProviderId());
            statement.setString(8, bot.getAiModel());
            statement.setInt(9, bot.isPinned() ? 1 : 0);
            statement.setInt(10, bot.isConnectedAppsEnabled() ? 1 : 0);
            statement.setString(11, writeConnectorScopes(bot.getConnectorScopes()));
            statement.setLong(12, bot.getCreatedAt());
            statement.setLong(13, bot.getUpdatedAt());
            statement.executeUpdate();
            return bot;
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public BotRecord update(BotRecord bot) {
        DomainValidation.validate(bot);
        String sql = "UPDATE bots SET name = ?, description = ?, avatar = ?, color = ?, "
                + "soul = ?, ai_provider_id = ?, ai_model = ?, pinned = ?, connected_apps_enabled = ?, "
                + "connector_scopes = ?, updated_at = ? WHERE id = ?";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, bot.getName());
            statement.setString(2, bot.getDescription());
            statement.setString(3, bot.getAvatar());
            statement.setString(4, bot.getColor());
            statement.setString(5, bot.getSoul());
            statement.setString(6, bot.getAiProviderId());
            statement.setString(7, bot.getAiModel());
            statement.setInt(8, bot.isPinned() ? 1 : 0);
            statement.setInt(9, bot.isConnectedAppsEnabled() ? 1 : 0);
            statement.setString(10, writeConnectorScopes(bot.getConnectorScopes()));
            statement.setLong(11, bot.getUpdatedAt());
            statement.setString(12, bot.getId());
            if (statement.executeUpdate() == 0) {
                throw new BotException(BotException.Reason.NOT_FOUND, "Bot 不存在");
            }
            return bot;
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public void setCoordinator(String botId, boolean enabled) {
        String sql = enabled ? """
                INSERT INTO bot_coordinator (slot, bot_id)
                SELECT 1, id FROM bots WHERE id = ?
                ON CONFLICT(slot) DO UPDATE SET bot_id = excluded.bot_id
                """ : "DELETE FROM bot_coordinator WHERE bot_id = ?";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, botId);
            if (statement.executeUpdate() == 0 && enabled) {
                throw new BotException(BotException.Reason.NOT_FOUND, "Bot 不存在");
            }
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public boolean delete(Connection connection, String id) throws SQLException {
        try (PreparedStatement coordinator = connection.prepareStatement(
                "DELETE FROM bot_coordinator WHERE bot_id = ?")) {
            coordinator.setString(1, id);
            coordinator.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM bots WHERE id = ?")) {
            statement.setString(1, id);
            return statement.executeUpdate() > 0;
        }
    }

    public void queueMemoryDeletion(Connection connection, String id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO pending_bot_memory_deletions (bot_id) VALUES (?)")) {
            statement.setString(1, id);
            statement.executeUpdate();
        }
    }

    public boolean hasPendingMemoryDeletion(Connection connection, String id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM pending_bot_memory_deletions WHERE bot_id = ?")) {
            statement.setString(1, id);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next();
            }
        }
    }

    public void completeMemoryDeletion(String id) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "DELETE FROM pending_bot_memory_deletions WHERE bot_id = ?")) {
            statement.setString(1, id);
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public long count() {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("SELECT COUNT(*) FROM bots");
             ResultSet row = statement.executeQuery()) {
            return row.next() ? row.getLong(1) : 0;
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    private void initialize() throws SQLException {
        SqliteConnections.enableWal(databaseUrl);
        try (Connection connection = open(); Statement statement = connection.createStatement()) {
            statement.execute(SCHEMA);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS bot_coordinator (
                      slot INTEGER PRIMARY KEY CHECK(slot = 1),
                      bot_id TEXT NOT NULL
                    )
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS pending_bot_memory_deletions (
                      bot_id TEXT PRIMARY KEY
                    )
                    """);
            boolean hasPinned = false;
            boolean hasSoul = false;
            boolean hasConnectedApps = false;
            boolean hasConnectorScopes = false;
            try (ResultSet columns = statement.executeQuery("PRAGMA table_info(bots)")) {
                while (columns.next()) {
                    String name = columns.getString("name");
                    hasPinned |= "pinned".equals(name);
                    hasSoul |= "soul".equals(name);
                    hasConnectedApps |= "connected_apps_enabled".equals(name);
                    hasConnectorScopes |= "connector_scopes".equals(name);
                }
            }
            if (!hasPinned) {
                statement.execute("ALTER TABLE bots ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0");
            }
            if (!hasSoul) {
                statement.execute("ALTER TABLE bots ADD COLUMN soul TEXT NOT NULL DEFAULT ''");
            }
            if (!hasConnectedApps) {
                statement.execute("ALTER TABLE bots ADD COLUMN connected_apps_enabled INTEGER NOT NULL DEFAULT 0");
            }
            if (!hasConnectorScopes) {
                statement.execute("ALTER TABLE bots ADD COLUMN connector_scopes TEXT NOT NULL DEFAULT '{}'");
            }
        }
        if (count() == 0 && canSeedDefaultBots()) {
            long now = System.currentTimeMillis();
            create(new BotRecord(
                    "frontend",
                    "前端工程师",
                    "帮助设计页面、改进交互和排查前端问题。",
                    "🎨",
                    "#e7ebf7",
                    null,
                    null,
                    false,
                    now,
                    now
            ));
            create(new BotRecord(
                    "backend",
                    "后端 Agent",
                    "帮助梳理 API、服务逻辑和数据库设计。",
                    "🛠️",
                    "#f2e5dd",
                    null,
                    null,
                    false,
                    now + 1,
                    now + 1
            ));
        }
    }

    private boolean canSeedDefaultBots() throws SQLException {
        try (Connection connection = open();
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("""
                     SELECT 1 FROM pending_bot_memory_deletions WHERE bot_id IN ('frontend', 'backend')
                     """)) {
            return !rows.next();
        }
    }

    private Connection open() throws SQLException {
        return SqliteConnections.open(databaseUrl);
    }

    private BotRecord read(ResultSet row) throws SQLException {
        BotRecord bot = new BotRecord(
                row.getString("id"),
                row.getString("name"),
                row.getString("description"),
                row.getString("soul"),
                row.getString("avatar"),
                row.getString("color"),
                row.getString("ai_provider_id"),
                row.getString("ai_model"),
                row.getInt("pinned") != 0,
                row.getInt("connected_apps_enabled") != 0,
                readConnectorScopes(row.getString("connector_scopes")),
                row.getLong("created_at"),
                row.getLong("updated_at")
        );
        bot.setCoordinator(row.getBoolean("coordinator"));
        return bot;
    }

    private String writeConnectorScopes(Map<String, String> connectorScopes) {
        try {
            return JSON.writeValueAsString(connectorScopes == null ? Map.of() : connectorScopes);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("无法保存连接器权限", exception);
        }
    }

    private Map<String, String> readConnectorScopes(String raw) {
        if (raw == null || raw.isBlank()) {
            return Map.of();
        }
        try {
            return Map.copyOf(JSON.readValue(raw, SCOPES_TYPE));
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("无法读取连接器权限", exception);
        }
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

    private BotException databaseFailure(SQLException exception) {
        return new BotException(BotException.Reason.INTERNAL,
                "无法访问 OpenBot Bot 数据：" + exception.getMessage());
    }
}
