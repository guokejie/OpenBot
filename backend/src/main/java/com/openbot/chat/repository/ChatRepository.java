package com.openbot.chat.repository;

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
import java.util.UUID;

import com.openbot.chat.domain.ChatAttachment;
import com.openbot.chat.domain.ChatException;
import com.openbot.chat.domain.ChatFile;
import com.openbot.chat.domain.ChatMessagePreview;
import com.openbot.chat.domain.ChatMessageRecord;
import com.openbot.chat.domain.ChatThreadRecord;
import com.openbot.common.persistence.SqliteConnections;
import com.openbot.common.validation.DomainValidation;
import com.openbot.search.domain.SearchHit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

@Repository
public class ChatRepository {

    private static final String THREAD_TABLE = """
            CREATE TABLE IF NOT EXISTS bot_threads (
              id TEXT PRIMARY KEY,
              bot_id TEXT NOT NULL,
              title TEXT NOT NULL,
              native_session_id TEXT,
              workspace_path TEXT,
              archived INTEGER NOT NULL DEFAULT 0,
              created_at INTEGER NOT NULL,
              updated_at INTEGER NOT NULL
            );
            """;
    private static final String MESSAGE_TABLE = """
            CREATE TABLE IF NOT EXISTS messages (
              id TEXT PRIMARY KEY,
              thread_id TEXT NOT NULL,
              role TEXT NOT NULL,
              kind TEXT NOT NULL,
              text TEXT NOT NULL,
              created_at INTEGER NOT NULL,
              source_thread_id TEXT
            );
            """;
    private static final String ATTACHMENT_TABLE = """
            CREATE TABLE IF NOT EXISTS chat_attachments (
              id TEXT PRIMARY KEY,
              message_id TEXT NOT NULL,
              name TEXT NOT NULL,
              content BLOB NOT NULL
            );
            """;
    private static final String THREAD_COLUMNS =
            "id, bot_id, title, native_session_id, workspace_path, archived, created_at, updated_at, model_id";

    private final String databaseUrl;

    public ChatRepository(
            @Value("${openbot.database-file:${user.home}/.openbot/openbot.db}") String databaseFile
    ) {
        this.databaseUrl = "jdbc:sqlite:" + java.nio.file.Path.of(databaseFile).toAbsolutePath().normalize();
        try {
            SqliteConnections.enableWal(databaseUrl);
            initialize();
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public List<ChatThreadRecord> threadsForBot(String botId, boolean includeArchived) {
        String sql = "SELECT " + THREAD_COLUMNS + " FROM bot_threads WHERE bot_id = ?"
                + " AND NOT EXISTS (SELECT 1 FROM project_room_steps s WHERE s.thread_id = bot_threads.id)"
                + (includeArchived ? "" : " AND archived = 0")
                + " ORDER BY updated_at DESC, created_at DESC, id";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, botId);
            try (ResultSet rows = statement.executeQuery()) {
                List<ChatThreadRecord> threads = new ArrayList<>();
                while (rows.next()) {
                    threads.add(readThread(rows));
                }
                return threads;
            }
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public Optional<ChatThreadRecord> findThread(String botId, String threadId) {
        String sql = "SELECT " + THREAD_COLUMNS + " FROM bot_threads WHERE bot_id = ? AND id = ?";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, botId);
            statement.setString(2, threadId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(readThread(row)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public Optional<ChatThreadRecord> mostRecentThread(String botId) {
        List<ChatThreadRecord> threads = threadsForBot(botId, false);
        return threads.isEmpty() ? Optional.empty() : Optional.of(threads.getFirst());
    }

    public ChatThreadRecord createThread(String botId, String title, String workspacePath) {
        long now = System.currentTimeMillis();
        ChatThreadRecord thread = new ChatThreadRecord(
                UUID.randomUUID().toString(),
                botId,
                title,
                null,
                workspacePath,
                false,
                now,
                now
        );
        DomainValidation.validate(thread);
        try (Connection connection = open()) {
            insertThread(connection, thread);
            return thread;
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    static void insertThread(Connection connection, ChatThreadRecord thread) throws SQLException {
        String sql = "INSERT INTO bot_threads(" + THREAD_COLUMNS + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bindThread(statement, thread);
            statement.executeUpdate();
        }
    }

    public ChatThreadRecord updateThread(
            String threadId,
            String title,
            String workspacePath,
            boolean archived
    ) {
        ChatThreadRecord existing = thread(threadId);
        DomainValidation.validate(new ChatThreadRecord(
                existing.getId(),
                existing.getBotId(),
                title,
                existing.getNativeSessionId(),
                workspacePath,
                archived,
                existing.getCreatedAt(),
                existing.getUpdatedAt()
        ));
        long now = System.currentTimeMillis();
        String sql = """
                UPDATE bot_threads SET title = ?, workspace_path = ?, archived = ?, updated_at = ?,
                  native_session_id = CASE WHEN workspace_path IS ? THEN native_session_id ELSE NULL END
                WHERE id = ?
                """;
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, title);
            statement.setString(2, workspacePath);
            statement.setInt(3, archived ? 1 : 0);
            statement.setLong(4, now);
            statement.setString(5, workspacePath);
            statement.setString(6, threadId);
            if (statement.executeUpdate() == 0) {
                throw new ChatException(ChatException.Reason.NOT_FOUND, "对话不存在");
            }
            return thread(threadId);
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public ChatThreadRecord updateModel(String threadId, String modelId) {
        String sql = """
                UPDATE bot_threads SET model_id = ?, updated_at = ?
                WHERE id = ? AND NOT EXISTS (
                  SELECT 1 FROM agent_turns WHERE thread_id = ? AND status = 'running'
                )
                """;
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, modelId);
            statement.setLong(2, System.currentTimeMillis());
            statement.setString(3, threadId);
            statement.setString(4, threadId);
            if (statement.executeUpdate() == 0) {
                thread(threadId);
                throw new ChatException(ChatException.Reason.CONFLICT, "请先停止当前任务再切换会话模型");
            }
            return thread(threadId);
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public ChatThreadRecord updateSession(String threadId, String nativeSessionId) {
        String sql = "UPDATE bot_threads SET native_session_id = ?, updated_at = ? WHERE id = ?";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, nativeSessionId);
            statement.setLong(2, System.currentTimeMillis());
            statement.setString(3, threadId);
            if (statement.executeUpdate() == 0) {
                throw new ChatException(ChatException.Reason.NOT_FOUND, "对话不存在");
            }
            return thread(threadId);
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    static ChatMessageRecord insertMessage(
            Connection connection, String threadId, String role, String text, List<ChatFile> files
    ) throws SQLException {
        ChatMessageRecord message = new ChatMessageRecord(
                UUID.randomUUID().toString(), threadId, role, "text", text, System.currentTimeMillis(), null
        );
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO messages(id, thread_id, role, kind, text, created_at) VALUES (?, ?, ?, ?, ?, ?)")) {
            statement.setString(1, message.getId());
            statement.setString(2, threadId);
            statement.setString(3, role);
            statement.setString(4, message.getKind());
            statement.setString(5, text);
            statement.setLong(6, message.getCreatedAt());
            statement.executeUpdate();
        }
        if (!files.isEmpty()) {
            try (PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO chat_attachments(id, message_id, name, content) VALUES (?, ?, ?, ?)")) {
                for (ChatFile file : files) {
                    String id = UUID.randomUUID().toString();
                    statement.setString(1, id);
                    statement.setString(2, message.getId());
                    statement.setString(3, file.getName());
                    statement.setBytes(4, file.getContent());
                    statement.executeUpdate();
                    message.getAttachments().add(new ChatAttachment(id, file.getName(), file.getContent().length));
                }
            }
        }
        try (PreparedStatement touch = connection.prepareStatement(
                "UPDATE bot_threads SET updated_at = ? WHERE id = ?")) {
            touch.setLong(1, message.getCreatedAt());
            touch.setString(2, threadId);
            if (touch.executeUpdate() == 0) {
                throw new ChatException(ChatException.Reason.NOT_FOUND, "对话不存在");
            }
        }
        return message;
    }

    public Map<String, ChatMessagePreview> latestBotMessages() {
        String sql = """
                WITH latest_per_bot AS (
                  SELECT t.bot_id, m.id, m.created_at,
                         ROW_NUMBER() OVER (PARTITION BY t.bot_id ORDER BY m.created_at DESC, m.id DESC) AS position
                  FROM bot_threads t JOIN messages m ON m.id = (
                    SELECT id FROM messages WHERE thread_id = t.id ORDER BY created_at DESC, id DESC LIMIT 1
                  )
                  WHERE t.archived = 0
                    AND NOT EXISTS (SELECT 1 FROM project_room_steps s WHERE s.thread_id = t.id)
                )
                SELECT latest.bot_id, latest.created_at,
                       COALESCE(NULLIF(substr(ltrim(m.text, char(9, 10, 13, 32)), 1, 240), ''), (
                         SELECT '[附件] ' || a.name FROM chat_attachments a WHERE a.message_id = m.id
                         ORDER BY a.rowid LIMIT 1
                       ), '') AS preview
                FROM latest_per_bot latest JOIN messages m ON m.id = latest.id
                WHERE latest.position = 1
                """;
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {
            Map<String, ChatMessagePreview> previews = new LinkedHashMap<>();
            while (rows.next()) {
                previews.put(rows.getString("bot_id"),
                        new ChatMessagePreview(rows.getString("preview"), rows.getLong("created_at")));
            }
            return previews;
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public List<ChatMessageRecord> messages(String threadId) {
        String sql = """
                SELECT m.*, a.id AS attachment_id, a.name AS attachment_name, length(a.content) AS attachment_size
                FROM messages m LEFT JOIN chat_attachments a ON a.message_id = m.id
                WHERE m.thread_id = ? ORDER BY m.created_at, m.id, a.rowid
                """;
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, threadId);
            try (ResultSet rows = statement.executeQuery()) {
                Map<String, ChatMessageRecord> messages = new LinkedHashMap<>();
                while (rows.next()) {
                    String id = rows.getString("id");
                    ChatMessageRecord message = messages.get(id);
                    if (message == null) {
                        message = readMessage(rows);
                        messages.put(id, message);
                    }
                    String attachmentId = rows.getString("attachment_id");
                    if (attachmentId != null) {
                        message.getAttachments().add(new ChatAttachment(
                                attachmentId, rows.getString("attachment_name"), rows.getLong("attachment_size")
                        ));
                    }
                }
                return List.copyOf(messages.values());
            }
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public List<ChatMessageRecord> recentMessagesBefore(String threadId, String messageId, int limit) {
        String sql = """
                SELECT m.* FROM messages m
                WHERE m.thread_id = ? AND m.role IN ('user', 'assistant') AND trim(m.text) <> ''
                  AND m.rowid < COALESCE((SELECT rowid FROM messages WHERE id = ? AND thread_id = m.thread_id), 9223372036854775807)
                ORDER BY m.created_at DESC, m.rowid DESC LIMIT ?
                """;
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, threadId);
            statement.setString(2, messageId);
            statement.setInt(3, limit);
            try (ResultSet rows = statement.executeQuery()) {
                List<ChatMessageRecord> messages = new ArrayList<>();
                while (rows.next()) {
                    messages.add(readMessage(rows));
                }
                return messages;
            }
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public List<ChatAttachment> attachments(String threadId, String messageId) {
        String sql = """
                SELECT a.id, a.name, length(a.content) AS size
                FROM chat_attachments a JOIN messages m ON m.id = a.message_id
                WHERE m.thread_id = ? AND m.id = ? ORDER BY a.rowid
                """;
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, threadId);
            statement.setString(2, messageId);
            try (ResultSet rows = statement.executeQuery()) {
                List<ChatAttachment> attachments = new ArrayList<>();
                while (rows.next()) {
                    attachments.add(new ChatAttachment(rows.getString("id"), rows.getString("name"), rows.getLong("size")));
                }
                return attachments;
            }
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public Optional<ChatFile> attachment(String threadId, String messageId, String attachmentId) {
        String sql = """
                SELECT a.name, a.content FROM chat_attachments a JOIN messages m ON m.id = a.message_id
                WHERE m.thread_id = ? AND m.id = ? AND a.id = ?
                """;
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, threadId);
            statement.setString(2, messageId);
            statement.setString(3, attachmentId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(new ChatFile(row.getString("name"), row.getBytes("content")))
                        : Optional.empty();
            }
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public List<SearchHit> searchMessages(String query, int limit) {
        String sql = """
                SELECT m.id AS message_id, m.role, m.text, m.created_at,
                       t.id AS thread_id, t.title AS thread_title,
                       t.bot_id, b.name AS bot_name
                FROM messages m
                JOIN bot_threads t ON t.id = m.thread_id
                LEFT JOIN bots b ON b.id = t.bot_id
                WHERE (lower(m.text) LIKE ? ESCAPE '\\'
                   OR EXISTS (
                       SELECT 1 FROM chat_attachments a
                       WHERE a.message_id = m.id AND lower(a.name) LIKE ? ESCAPE '\\'
                   ))
                  AND NOT EXISTS (SELECT 1 FROM project_room_steps s WHERE s.thread_id = t.id)
                ORDER BY m.created_at DESC, m.id
                LIMIT ?
                """;
        String pattern = "%" + escapeLike(query.toLowerCase(java.util.Locale.ROOT)) + "%";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, pattern);
            statement.setString(2, pattern);
            statement.setInt(3, limit);
            try (ResultSet rows = statement.executeQuery()) {
                List<SearchHit> hits = new ArrayList<>();
                while (rows.next()) {
                    String text = rows.getString("text");
                    String role = rows.getString("role");
                    hits.add(new SearchHit(
                            "message",
                            rows.getString("bot_id"),
                            rows.getString("bot_name"),
                            rows.getString("thread_id"),
                            rows.getString("thread_title"),
                            rows.getString("message_id"),
                            "user".equals(role) ? "你的消息" : "Bot 消息",
                            text,
                            rows.getLong("created_at")
                    ));
                }
                return hits;
            }
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public List<SearchHit> searchEvents(String query, int limit) {
        String sql = """
                SELECT e.turn_id, e.data, e.created_at,
                       t.id AS thread_id, t.title AS thread_title,
                       t.bot_id, b.name AS bot_name
                FROM agent_events e
                JOIN bot_threads t ON t.id = e.thread_id
                LEFT JOIN bots b ON b.id = t.bot_id
                WHERE lower(e.data) LIKE ? ESCAPE '\\'
                  AND e.type IN ('tool.started', 'tool.completed', 'turn.failed', 'turn.completed')
                  AND NOT EXISTS (SELECT 1 FROM project_room_steps s WHERE s.thread_id = t.id)
                ORDER BY e.created_at DESC, e.id DESC
                LIMIT ?
                """;
        String pattern = "%" + escapeLike(query.toLowerCase(java.util.Locale.ROOT)) + "%";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, pattern);
            statement.setInt(2, limit);
            try (ResultSet rows = statement.executeQuery()) {
                List<SearchHit> hits = new ArrayList<>();
                while (rows.next()) {
                    hits.add(new SearchHit(
                            "event",
                            rows.getString("bot_id"),
                            rows.getString("bot_name"),
                            rows.getString("thread_id"),
                            rows.getString("thread_title"),
                            null,
                            "回合事件",
                            rows.getString("data"),
                            rows.getLong("created_at")
                    ));
                }
                return hits;
            }
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public void deleteThread(String threadId) {
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            try {
                deleteThreadRows(connection, "id = ?", threadId);
                connection.commit();
            } catch (SQLException exception) {
                connection.rollback();
                throw exception;
            }
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    public void deleteForBot(Connection connection, String botId) throws SQLException {
        deleteThreadRows(connection, "bot_id = ?", botId);
    }

    static void deleteThread(Connection connection, String threadId) throws SQLException {
        deleteThreadRows(connection, "id = ?", threadId);
    }

    public ChatThreadRecord thread(String threadId) {
        return findById(threadId)
                .orElseThrow(() -> new ChatException(ChatException.Reason.NOT_FOUND, "对话不存在"));
    }

    private static void deleteThreadRows(Connection connection, String condition, String owner) throws SQLException {
        String select = "SELECT id FROM bot_threads WHERE " + condition;
        try (PreparedStatement selectThreads = connection.prepareStatement(select)) {
            selectThreads.setString(1, owner);
            List<String> ids = new ArrayList<>();
            try (ResultSet rows = selectThreads.executeQuery()) {
                while (rows.next()) {
                    ids.add(rows.getString("id"));
                }
            }
            for (String threadId : ids) {
                try (PreparedStatement unlinkResults = connection.prepareStatement(
                        "UPDATE messages SET source_thread_id = NULL WHERE source_thread_id = ?")) {
                    unlinkResults.setString(1, threadId);
                    unlinkResults.executeUpdate();
                }
                try (PreparedStatement attachments = connection.prepareStatement(
                        "DELETE FROM chat_attachments WHERE message_id IN (SELECT id FROM messages WHERE thread_id = ?)")) {
                    attachments.setString(1, threadId);
                    attachments.executeUpdate();
                }
                try (PreparedStatement deleteMessages = connection.prepareStatement(
                        "DELETE FROM messages WHERE thread_id = ?")) {
                    deleteMessages.setString(1, threadId);
                    deleteMessages.executeUpdate();
                }
                try (PreparedStatement deleteEvents = connection.prepareStatement(
                        "DELETE FROM agent_events WHERE thread_id = ?")) {
                    deleteEvents.setString(1, threadId);
                    deleteEvents.executeUpdate();
                }
                try (PreparedStatement deleteTurns = connection.prepareStatement(
                        "DELETE FROM agent_turns WHERE thread_id = ?")) {
                    deleteTurns.setString(1, threadId);
                    deleteTurns.executeUpdate();
                }
            }
        }
        try (PreparedStatement deleteThreads = connection.prepareStatement(
                "DELETE FROM bot_threads WHERE " + condition)) {
            deleteThreads.setString(1, owner);
            deleteThreads.executeUpdate();
        }
    }

    private Optional<ChatThreadRecord> findById(String threadId) {
        String sql = "SELECT " + THREAD_COLUMNS + " FROM bot_threads WHERE id = ?";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, threadId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(readThread(row)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    private void initialize() {
        try (Connection connection = open(); Statement statement = connection.createStatement()) {
            statement.execute(THREAD_TABLE);
            RoomRepository.initialize(statement);
            if (!hasColumn(connection, "bot_threads", "workspace_path")) {
                migrateLegacyThreads(connection);
            }
            if (!hasColumn(connection, "bot_threads", "model_id")) {
                statement.execute("ALTER TABLE bot_threads ADD COLUMN model_id TEXT");
            }
            statement.execute(MESSAGE_TABLE);
            if (!hasColumn(connection, "messages", "source_thread_id")) {
                statement.execute("ALTER TABLE messages ADD COLUMN source_thread_id TEXT");
            }
            statement.execute("CREATE INDEX IF NOT EXISTS messages_source_thread "
                    + "ON messages(source_thread_id) WHERE source_thread_id IS NOT NULL");
            statement.execute(ATTACHMENT_TABLE);
            statement.execute("CREATE INDEX IF NOT EXISTS chat_attachments_message ON chat_attachments(message_id)");
            statement.execute("CREATE INDEX IF NOT EXISTS bot_threads_bot_updated "
                    + "ON bot_threads(bot_id, archived, updated_at)");
            statement.execute("CREATE INDEX IF NOT EXISTS messages_thread_created "
                    + "ON messages(thread_id, created_at, id)");
        } catch (SQLException exception) {
            throw databaseFailure(exception);
        }
    }

    private boolean hasColumn(Connection connection, String table, String column) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet columns = statement.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (columns.next()) {
                if (column.equals(columns.getString("name"))) {
                    return true;
                }
            }
            return false;
        }
    }

    private void migrateLegacyThreads(Connection connection) throws SQLException {
        connection.setAutoCommit(false);
        try (Statement statement = connection.createStatement()) {
            statement.execute("DROP TABLE IF EXISTS bot_threads_migrated");
            statement.execute("""
                    CREATE TABLE bot_threads_migrated (
                      id TEXT PRIMARY KEY,
                      bot_id TEXT NOT NULL,
                      title TEXT NOT NULL,
                      native_session_id TEXT,
                      workspace_path TEXT,
                      archived INTEGER NOT NULL DEFAULT 0,
                      created_at INTEGER NOT NULL,
                      updated_at INTEGER NOT NULL
                    )
                    """);
            statement.execute("""
                    INSERT INTO bot_threads_migrated
                      (id, bot_id, title, native_session_id, workspace_path, archived, created_at, updated_at)
                    SELECT id, bot_id, title, native_session_id, NULL, 0, created_at, updated_at
                    FROM bot_threads
                    """);
            statement.execute("DROP TABLE bot_threads");
            statement.execute("ALTER TABLE bot_threads_migrated RENAME TO bot_threads");
            connection.commit();
        } catch (SQLException exception) {
            connection.rollback();
            throw exception;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    private static void bindThread(PreparedStatement statement, ChatThreadRecord thread) throws SQLException {
        statement.setString(1, thread.getId());
        statement.setString(2, thread.getBotId());
        statement.setString(3, thread.getTitle());
        statement.setString(4, thread.getNativeSessionId());
        statement.setString(5, thread.getWorkspacePath());
        statement.setInt(6, thread.isArchived() ? 1 : 0);
        statement.setLong(7, thread.getCreatedAt());
        statement.setLong(8, thread.getUpdatedAt());
        statement.setString(9, thread.getModelId());
    }

    private Connection open() throws SQLException {
        return SqliteConnections.open(databaseUrl);
    }

    private ChatThreadRecord readThread(ResultSet row) throws SQLException {
        return new ChatThreadRecord(
                row.getString("id"),
                row.getString("bot_id"),
                row.getString("title"),
                row.getString("native_session_id"),
                row.getString("workspace_path"),
                row.getInt("archived") != 0,
                row.getLong("created_at"),
                row.getLong("updated_at"),
                row.getString("model_id")
        );
    }

    private ChatMessageRecord readMessage(ResultSet row) throws SQLException {
        return new ChatMessageRecord(
                row.getString("id"),
                row.getString("thread_id"),
                row.getString("role"),
                row.getString("kind"),
                row.getString("text"),
                row.getLong("created_at"),
                row.getString("source_thread_id")
        );
    }

    private ChatException databaseFailure(SQLException exception) {
        return new ChatException(
                ChatException.Reason.INTERNAL,
                "无法访问 OpenBot 对话数据：" + exception.getMessage()
        );
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
