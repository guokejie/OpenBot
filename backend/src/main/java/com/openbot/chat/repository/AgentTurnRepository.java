package com.openbot.chat.repository;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.chat.domain.AgentEventRecord;
import com.openbot.chat.domain.AgentTurnRecord;
import com.openbot.chat.domain.ChatException;
import com.openbot.chat.domain.ChatFile;
import com.openbot.common.persistence.SqliteConnections;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

@Repository
public class AgentTurnRepository {

    private static final String TURN_COLUMNS = "id, thread_id, status, native_session_id, prompt_text, retry_of, "
            + "answer_text, error, created_at, updated_at, user_message_id, workspace_path, output_path, unattended, delegation_source_turn_id";
    private static final TypeReference<Map<String, Object>> EVENT_DATA = new TypeReference<>() {
    };
    private static final String SCHEMA = """
            CREATE TABLE IF NOT EXISTS agent_turns (
              id TEXT PRIMARY KEY,
              thread_id TEXT NOT NULL,
              status TEXT NOT NULL,
              native_session_id TEXT,
              prompt_text TEXT NOT NULL DEFAULT '',
              retry_of TEXT,
              user_message_id TEXT,
              workspace_path TEXT,
              output_path TEXT,
              unattended INTEGER NOT NULL DEFAULT 0,
              delegation_source_turn_id TEXT,
              answer_text TEXT NOT NULL DEFAULT '',
              error TEXT,
              created_at INTEGER NOT NULL,
              updated_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS agent_events (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              turn_id TEXT NOT NULL,
              thread_id TEXT NOT NULL,
              type TEXT NOT NULL,
              data TEXT NOT NULL,
              created_at INTEGER NOT NULL
            );
            CREATE INDEX IF NOT EXISTS agent_events_thread_id
              ON agent_events(thread_id, id);
            CREATE UNIQUE INDEX IF NOT EXISTS agent_turns_one_active
              ON agent_turns(thread_id) WHERE status = 'running';
            """;

    private final String databaseUrl;
    private final ObjectMapper json;

    public AgentTurnRepository(
            @Value("${openbot.database-file:${user.home}/.openbot/openbot.db}") String databaseFile,
            ObjectMapper json
    ) {
        Path file = Path.of(databaseFile).toAbsolutePath().normalize();
        try {
            Path parent = file.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            this.databaseUrl = "jdbc:sqlite:" + file;
            this.json = json;
            SqliteConnections.enableWal(databaseUrl);
            initialize();
        } catch (Exception exception) {
            throw new IllegalStateException("无法初始化 OpenBot Turn 数据库", exception);
        }
    }

    public AgentTurnRecord create(String id, String threadId, String nativeSessionId, long now) {
        return create(id, threadId, nativeSessionId, now, null, List.of());
    }

    public AgentTurnRecord create(
            String id, String threadId, String nativeSessionId, long now, String message, List<ChatFile> files
    ) {
        return create(id, threadId, nativeSessionId, now, message, files, null, true);
    }

    public AgentTurnRecord create(
            String id, String threadId, String nativeSessionId, long now, String prompt,
            List<ChatFile> files, String retryOf, boolean recordUserMessage
    ) {
        return create(id, threadId, nativeSessionId, now, prompt, files, retryOf,
                recordUserMessage, null, null, false, null, null);
    }

    public AgentTurnRecord create(
            String id, String threadId, String nativeSessionId, long now, String prompt,
            List<ChatFile> files, String retryOf, boolean recordUserMessage,
            String userMessageId, String workspacePath, boolean unattended, String delegationSourceTurnId,
            TurnClaim claim
    ) {
        AgentTurnRecord turn = new AgentTurnRecord(
                id, threadId, "running", nativeSessionId, prompt == null ? "" : prompt, retryOf,
                "", null, now, now, userMessageId, workspacePath, null, unattended, delegationSourceTurnId
        );
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            try {
                if (claim != null) {
                    claim.claim(connection, id);
                }
                insertTurn(connection, turn);
                if (recordUserMessage && prompt != null) {
                    turn.setUserMessageId(ChatRepository.insertMessage(connection, threadId, "user", prompt, files).getId());
                    try (PreparedStatement link = connection.prepareStatement(
                            "UPDATE agent_turns SET user_message_id = ? WHERE id = ?")) {
                        link.setString(1, turn.getUserMessageId());
                        link.setString(2, id);
                        link.executeUpdate();
                    }
                }
                if (retryOf != null && claim == null) {
                    try (PreparedStatement reset = connection.prepareStatement(
                            "UPDATE bot_threads SET native_session_id = NULL WHERE id = ?")) {
                        reset.setString(1, threadId);
                        reset.executeUpdate();
                    }
                }
                connection.commit();
                return turn;
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        } catch (SQLException exception) {
            if (active(threadId).isPresent()) {
                throw new ChatException(ChatException.Reason.CONFLICT, "这个 Bot 正在回复上一条消息");
            }
            throw databaseFailure(exception);
        }
    }

    private void insertTurn(Connection connection, AgentTurnRecord turn) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO agent_turns(" + TURN_COLUMNS + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            statement.setString(1, turn.getId());
            statement.setString(2, turn.getThreadId());
            statement.setString(3, turn.getStatus());
            statement.setString(4, turn.getNativeSessionId());
            statement.setString(5, turn.getPromptText());
            statement.setString(6, turn.getRetryOf());
            statement.setString(7, turn.getAnswerText());
            statement.setString(8, turn.getError());
            statement.setLong(9, turn.getCreatedAt());
            statement.setLong(10, turn.getUpdatedAt());
            statement.setString(11, turn.getUserMessageId());
            statement.setString(12, turn.getWorkspacePath());
            statement.setString(13, turn.getOutputPath());
            statement.setBoolean(14, turn.isUnattended());
            statement.setString(15, turn.getDelegationSourceTurnId());
            statement.executeUpdate();
        }
    }

    public Optional<AgentTurnRecord> active(String threadId) {
        return findOne(
                "SELECT " + TURN_COLUMNS + " FROM agent_turns WHERE thread_id = ? AND status = 'running'",
                threadId
        );
    }

    public Optional<AgentTurnRecord> find(String turnId) {
        return findOne(
                "SELECT " + TURN_COLUMNS + " FROM agent_turns WHERE id = ?",
                turnId
        );
    }

    public List<AgentTurnRecord> turnsForThread(String threadId) {
        String sql = "SELECT " + TURN_COLUMNS + " FROM agent_turns WHERE thread_id = ? ORDER BY created_at, id";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, threadId);
            try (ResultSet rows = statement.executeQuery()) {
                List<AgentTurnRecord> turns = new ArrayList<>();
                while (rows.next()) {
                    turns.add(readTurn(rows));
                }
                return turns;
            }
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public void updateSession(String turnId, String nativeSessionId) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE agent_turns SET native_session_id = ?, updated_at = ? WHERE id = ?")) {
            statement.setString(1, nativeSessionId);
            statement.setLong(2, System.currentTimeMillis());
            statement.setString(3, turnId);
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public void updateOutputPath(String turnId, String outputPath) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE agent_turns SET output_path = ? WHERE id = ? AND status = 'running'")) {
            statement.setString(1, outputPath);
            statement.setString(2, turnId);
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public void appendAnswer(String turnId, String delta) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE agent_turns SET answer_text = answer_text || ?, updated_at = ? WHERE id = ? AND status = 'running'")) {
            statement.setString(1, delta);
            statement.setLong(2, System.currentTimeMillis());
            statement.setString(3, turnId);
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public boolean settle(
            AgentTurnRecord turn, String status, String error, String answer, List<ChatFile> files
    ) {
        String sql = """
                UPDATE agent_turns
                SET status = ?, error = ?, answer_text = COALESCE(?, answer_text), updated_at = ?
                WHERE id = ? AND status = 'running'
                """;
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, status);
                statement.setString(2, error);
                statement.setString(3, answer);
                statement.setLong(4, System.currentTimeMillis());
                statement.setString(5, turn.getId());
                boolean changed = statement.executeUpdate() == 1;
                if (changed && (answer != null && !answer.isBlank() || !files.isEmpty())) {
                    String messageId = ChatRepository.insertMessage(
                            connection, turn.getThreadId(), "assistant", answer, files).getId();
                    try (PreparedStatement link = connection.prepareStatement(
                            "UPDATE agent_turns SET assistant_message_id = ? WHERE id = ?")) {
                        link.setString(1, messageId);
                        link.setString(2, turn.getId());
                        link.executeUpdate();
                    }
                }
                connection.commit();
                return changed;
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public String assistantMessageId(String turnId) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT assistant_message_id FROM agent_turns WHERE id = ?")) {
            statement.setString(1, turnId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? row.getString(1) : null;
            }
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public AgentEventRecord appendEvent(
            String turnId,
            String threadId,
            String type,
            Map<String, Object> data,
            long now
    ) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO agent_events(turn_id, thread_id, type, data, created_at) VALUES (?, ?, ?, ?, ?)",
                     Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, turnId);
            statement.setString(2, threadId);
            statement.setString(3, type);
            statement.setString(4, json.writeValueAsString(data == null ? Map.of() : data));
            statement.setLong(5, now);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new ChatException(ChatException.Reason.INTERNAL, "无法保存 Agent 事件");
                }
                return new AgentEventRecord(keys.getLong(1), turnId, threadId, type, data, now);
            }
        } catch (SQLException | JsonProcessingException exception) {
            throw new ChatException(ChatException.Reason.INTERNAL, "无法保存 Agent 事件：" + exception.getMessage());
        }
    }

    public List<AgentEventRecord> events(String threadId, long after) {
        return events(threadId, after, "id > ?");
    }

    public List<AgentEventRecord> visibleEvents(String threadId) {
        return events(
                threadId,
                -1,
                "id >= ? AND type NOT IN ('assistant.delta', 'turn.started')"
        );
    }

    public List<AgentEventRecord> eventsForTurn(String threadId, String turnId) {
        String sql = "SELECT id, turn_id, thread_id, type, data, created_at FROM agent_events "
                + "WHERE thread_id = ? AND turn_id = ? ORDER BY created_at, id";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, threadId);
            statement.setString(2, turnId);
            try (ResultSet rows = statement.executeQuery()) {
                List<AgentEventRecord> events = new ArrayList<>();
                while (rows.next()) {
                    events.add(readEvent(rows));
                }
                return events;
            }
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public List<AgentEventRecord> toolEventsForRequest(AgentTurnRecord turn) {
        String sql = """
                SELECT e.id, e.turn_id, e.thread_id, e.type, e.data, e.created_at
                FROM agent_events e JOIN agent_turns t ON t.id = e.turn_id
                WHERE e.thread_id = ? AND e.type IN ('tool.started', 'tool.completed', 'delegation.started')
                  AND (t.id = ? OR t.user_message_id = ?)
                ORDER BY e.id
                """;
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, turn.getThreadId());
            statement.setString(2, turn.getId());
            statement.setString(3, turn.getUserMessageId());
            try (ResultSet rows = statement.executeQuery()) {
                List<AgentEventRecord> events = new ArrayList<>();
                while (rows.next()) {
                    events.add(readEvent(rows));
                }
                return events;
            }
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public long latestEventId(String threadId) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT COALESCE(MAX(id), 0) FROM agent_events WHERE thread_id = ?")) {
            statement.setString(1, threadId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? row.getLong(1) : 0;
            }
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    private List<AgentEventRecord> events(String threadId, long after, String condition) {
        String sql = "SELECT id, turn_id, thread_id, type, data, created_at FROM agent_events "
                + "WHERE thread_id = ? AND " + condition + " ORDER BY id";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, threadId);
            statement.setLong(2, after);
            try (ResultSet rows = statement.executeQuery()) {
                List<AgentEventRecord> events = new ArrayList<>();
                while (rows.next()) {
                    events.add(readEvent(rows));
                }
                return events;
            }
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    private Optional<AgentTurnRecord> findOne(String sql, String value) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, value);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(readTurn(row)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    private void initialize() throws SQLException {
        try (Connection connection = open(); Statement statement = connection.createStatement()) {
            for (String sql : (SCHEMA + DelegationRepository.SCHEMA).split(";")) {
                if (!sql.isBlank()) {
                    statement.execute(sql);
                }
            }
            ensureColumn(connection, "agent_turns", "prompt_text", "TEXT NOT NULL DEFAULT ''");
            ensureColumn(connection, "agent_turns", "retry_of", "TEXT");
            ensureColumn(connection, "agent_turns", "user_message_id", "TEXT");
            ensureColumn(connection, "agent_turns", "workspace_path", "TEXT");
            ensureColumn(connection, "agent_turns", "output_path", "TEXT");
            ensureColumn(connection, "agent_turns", "unattended", "INTEGER NOT NULL DEFAULT 0");
            ensureColumn(connection, "agent_turns", "delegation_source_turn_id", "TEXT");
            ensureColumn(connection, "agent_turns", "assistant_message_id", "TEXT");
            UsageRepository.initialize(connection);
            settleInterruptedTurns(connection);
        }
    }

    private void settleInterruptedTurns(Connection connection) throws SQLException {
        long now = System.currentTimeMillis();
        connection.setAutoCommit(false);
        try (PreparedStatement event = connection.prepareStatement("""
                INSERT INTO agent_events(turn_id, thread_id, type, data, created_at)
                SELECT id, thread_id, 'turn.failed', json_object('message', ?), ? FROM agent_turns
                WHERE status = 'running'
                """);
             PreparedStatement update = connection.prepareStatement("""
                UPDATE agent_turns SET status = 'failed', error = ?, updated_at = ? WHERE status = 'running'
                """)) {
            event.setString(1, AgentTurnRecord.INTERRUPTION_MESSAGE);
            event.setLong(2, now);
            event.executeUpdate();
            update.setString(1, AgentTurnRecord.INTERRUPTION_MESSAGE);
            update.setLong(2, now);
            update.executeUpdate();
            connection.commit();
        } catch (SQLException exception) {
            connection.rollback();
            throw exception;
        }
    }

    private AgentTurnRecord readTurn(ResultSet row) throws SQLException {
        return new AgentTurnRecord(
                row.getString("id"),
                row.getString("thread_id"),
                row.getString("status"),
                row.getString("native_session_id"),
                row.getString("prompt_text"),
                row.getString("retry_of"),
                row.getString("answer_text"),
                row.getString("error"),
                row.getLong("created_at"),
                row.getLong("updated_at"),
                row.getString("user_message_id"),
                row.getString("workspace_path"),
                row.getString("output_path"),
                row.getBoolean("unattended"),
                row.getString("delegation_source_turn_id")
        );
    }

    private AgentEventRecord readEvent(ResultSet row) throws SQLException {
        String raw = row.getString("data");
        try {
            Map<String, Object> data = raw == null || raw.isBlank()
                    ? new LinkedHashMap<>()
                    : json.readValue(raw, EVENT_DATA);
            return new AgentEventRecord(
                    row.getLong("id"),
                    row.getString("turn_id"),
                    row.getString("thread_id"),
                    row.getString("type"),
                    data,
                    row.getLong("created_at")
            );
        } catch (JsonProcessingException exception) {
            throw new SQLException("无法读取 Agent 事件", exception);
        }
    }

    private Connection open() throws SQLException {
        return SqliteConnections.open(databaseUrl);
    }

    private void ensureColumn(Connection connection, String table, String column, String definition)
            throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (rows.next()) {
                if (column.equals(rows.getString("name"))) {
                    return;
                }
            }
        }
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
        }
    }

    private ChatException databaseFailure(SQLException exception) {
        return new ChatException(
                ChatException.Reason.INTERNAL,
                "无法访问 OpenBot Turn 数据：" + exception.getMessage()
        );
    }
    @FunctionalInterface
    public interface TurnClaim {
        void claim(Connection connection, String turnId) throws SQLException;
    }
}
