package com.openbot.chat.repository;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.openbot.bot.domain.BotRecord;
import com.openbot.chat.domain.ChatException;
import com.openbot.chat.domain.ChatThreadRecord;
import com.openbot.chat.domain.ProjectRoom;
import com.openbot.chat.domain.ProjectRoom.Request;
import com.openbot.chat.domain.ProjectRoom.Step;
import com.openbot.chat.domain.ProjectRoom.View;
import com.openbot.common.persistence.SqliteConnections;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

@Repository
public class RoomRepository {

    private static final int PAGE_SIZE = 30;
    private static final String STEP_COLUMNS = """
            s.*, COALESCE(t.answer_text, s.answer) AS displayed_answer,
            CASE WHEN s.status = 'cancelled' THEN 'cancelled' ELSE COALESCE(t.status, s.status) END AS displayed_status,
            COALESCE(s.error, t.error) AS displayed_error, t.id IS NOT NULL AS detail_available
            """;
    private final String databaseUrl;

    public RoomRepository(@Value("${openbot.database-file:${user.home}/.openbot/openbot.db}") String file) {
        databaseUrl = "jdbc:sqlite:" + Path.of(file).toAbsolutePath().normalize();
    }

    static void initialize(Statement statement) throws SQLException {
        for (String sql : """
                CREATE TABLE IF NOT EXISTS project_rooms (
                  id TEXT PRIMARY KEY, name TEXT NOT NULL, default_bot_id TEXT NOT NULL,
                  workspace_path TEXT, revision INTEGER NOT NULL, updated_at INTEGER NOT NULL
                );
                CREATE TABLE IF NOT EXISTS project_room_members (
                  room_id TEXT NOT NULL, bot_id TEXT NOT NULL, position INTEGER NOT NULL,
                  PRIMARY KEY (room_id, bot_id)
                );
                CREATE TABLE IF NOT EXISTS project_room_requests (
                  sequence INTEGER PRIMARY KEY AUTOINCREMENT, id TEXT NOT NULL UNIQUE,
                  room_id TEXT NOT NULL, client_id TEXT NOT NULL, text TEXT NOT NULL, created_at INTEGER NOT NULL,
                  UNIQUE (room_id, client_id)
                );
                CREATE INDEX IF NOT EXISTS project_room_history ON project_room_requests(room_id, sequence);
                CREATE TABLE IF NOT EXISTS project_room_steps (
                  id TEXT PRIMARY KEY, request_id TEXT NOT NULL, room_id TEXT NOT NULL,
                  position INTEGER NOT NULL, bot_id TEXT NOT NULL, bot_name TEXT NOT NULL,
                  avatar TEXT NOT NULL, color TEXT NOT NULL, thread_id TEXT NOT NULL,
                  turn_id TEXT, status TEXT NOT NULL DEFAULT 'queued',
                  answer TEXT NOT NULL DEFAULT '', error TEXT
                );
                CREATE INDEX IF NOT EXISTS project_room_steps_request ON project_room_steps(request_id, position);
                CREATE INDEX IF NOT EXISTS project_room_steps_state ON project_room_steps(room_id, status);
                CREATE UNIQUE INDEX IF NOT EXISTS project_room_step_thread ON project_room_steps(thread_id);
                CREATE UNIQUE INDEX IF NOT EXISTS project_room_one_running
                    ON project_room_steps(room_id) WHERE status = 'running';
                """.split(";")) {
            if (!sql.isBlank()) statement.execute(sql);
        }
    }

    public ProjectRoom get(String id) {
        try (Connection connection = open()) {
            return get(connection, id);
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public List<ProjectRoom> list() {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("SELECT * FROM project_rooms ORDER BY updated_at DESC, id");
             ResultSet rows = statement.executeQuery()) {
            List<ProjectRoom> result = new ArrayList<>();
            while (rows.next()) result.add(readRoom(connection, rows));
            return result;
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public ProjectRoom save(String id, String name, List<String> members, String defaultBotId, String workspace) {
        String roomId = id == null ? UUID.randomUUID().toString() : id;
        return write(connection -> {
            String sql = id == null ? """
                    INSERT INTO project_rooms (name, default_bot_id, workspace_path, updated_at, id, revision)
                    VALUES (?, ?, ?, ?, ?, 1)
                    """ : """
                    UPDATE project_rooms SET name = ?, default_bot_id = ?, workspace_path = ?,
                      updated_at = ?, revision = revision + 1 WHERE id = ?
                      AND NOT EXISTS (SELECT 1 FROM project_room_steps s LEFT JOIN agent_turns t ON t.id = s.turn_id
                                      WHERE s.room_id = project_rooms.id
                                        AND (s.status IN ('queued', 'running') OR t.status = 'running'))
                    """;
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, name);
                statement.setString(2, defaultBotId);
                statement.setString(3, workspace);
                statement.setLong(4, System.currentTimeMillis());
                statement.setString(5, roomId);
                if (statement.executeUpdate() == 0) {
                    get(connection, roomId);
                    throw conflict("请先等待群任务完成，或停止任务后再编辑群设置");
                }
            }
            try (PreparedStatement delete = connection.prepareStatement("DELETE FROM project_room_members WHERE room_id = ?");
                 PreparedStatement insert = connection.prepareStatement(
                         "INSERT INTO project_room_members(room_id, bot_id, position) VALUES (?, ?, ?)")) {
                delete.setString(1, roomId);
                delete.executeUpdate();
                for (int position = 0; position < members.size(); position++) {
                    insert.setString(1, roomId);
                    insert.setString(2, members.get(position));
                    insert.setInt(3, position);
                    insert.addBatch();
                }
                insert.executeBatch();
            }
            return get(connection, roomId);
        });
    }

    public void delete(String id) {
        write(connection -> {
            get(connection, id);
            try (PreparedStatement active = connection.prepareStatement("""
                    SELECT 1 FROM project_room_steps s LEFT JOIN agent_turns t ON t.id = s.turn_id
                    WHERE s.room_id = ? AND (s.status IN ('queued', 'running') OR t.status = 'running')
                    LIMIT 1
                    """)) {
                active.setString(1, id);
                try (ResultSet row = active.executeQuery()) {
                    if (row.next()) throw conflict("请先等待群任务完成，或停止任务后再删除群聊");
                }
            }
            List<String> threadIds = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT thread_id FROM project_room_steps WHERE room_id = ?")) {
                statement.setString(1, id);
                try (ResultSet rows = statement.executeQuery()) {
                    while (rows.next()) threadIds.add(rows.getString(1));
                }
            }
            for (String threadId : threadIds) {
                try (PreparedStatement jobs = connection.prepareStatement("""
                        DELETE FROM delegation_jobs
                        WHERE thread_id = ? OR batch_id IN (
                          SELECT id FROM delegation_batches WHERE source_thread = ?
                        )
                        """)) {
                    jobs.setString(1, threadId);
                    jobs.setString(2, threadId);
                    jobs.executeUpdate();
                }
                try (PreparedStatement batches = connection.prepareStatement(
                        "DELETE FROM delegation_batches WHERE source_thread = ?")) {
                    batches.setString(1, threadId);
                    batches.executeUpdate();
                }
                ChatRepository.deleteThread(connection, threadId);
            }
            for (String sql : List.of(
                    "DELETE FROM project_room_steps WHERE room_id = ?",
                    "DELETE FROM project_room_requests WHERE room_id = ?",
                    "DELETE FROM project_room_members WHERE room_id = ?",
                    "DELETE FROM project_rooms WHERE id = ?"
            )) {
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    statement.setString(1, id);
                    statement.executeUpdate();
                }
            }
            return null;
        });
    }

    public void enqueue(ProjectRoom room, String clientId, String text, List<BotRecord> targets, String workspace) {
        write(connection -> {
            String requestId = UUID.randomUUID().toString();
            long now = System.currentTimeMillis();
            try (PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO project_room_requests(id, room_id, client_id, text, created_at)
                    SELECT ?, id, ?, ?, ? FROM project_rooms WHERE id = ? AND revision = ?
                    ON CONFLICT(room_id, client_id) DO NOTHING
                    """)) {
                statement.setString(1, requestId);
                statement.setString(2, clientId);
                statement.setString(3, text);
                statement.setLong(4, now);
                statement.setString(5, room.getId());
                statement.setLong(6, room.getRevision());
                if (statement.executeUpdate() == 0) {
                    if (hasRequest(connection, room.getId(), clientId)) return null;
                    throw conflict("群成员或设置已更新，请刷新后重新发送");
                }
            }
            try (PreparedStatement insert = connection.prepareStatement("""
                    INSERT INTO project_room_steps(id, request_id, room_id, position, bot_id, bot_name, avatar, color, thread_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """)) {
                int position = 0;
                for (BotRecord bot : targets) {
                    ChatThreadRecord thread = new ChatThreadRecord(UUID.randomUUID().toString(), bot.getId(),
                            "群聊 · " + room.getName(), null, workspace, false, now, now);
                    ChatRepository.insertThread(connection, thread);
                    insert.setString(1, UUID.randomUUID().toString());
                    insert.setString(2, requestId);
                    insert.setString(3, room.getId());
                    insert.setInt(4, position++);
                    insert.setString(5, bot.getId());
                    insert.setString(6, bot.getName());
                    insert.setString(7, bot.getAvatar());
                    insert.setString(8, bot.getColor());
                    insert.setString(9, thread.getId());
                    insert.executeUpdate();
                }
            }
            try (PreparedStatement touch = connection.prepareStatement("UPDATE project_rooms SET updated_at = ? WHERE id = ?")) {
                touch.setLong(1, now);
                touch.setString(2, room.getId());
                touch.executeUpdate();
            }
            return null;
        });
    }

    private boolean hasRequest(Connection connection, String roomId, String clientId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM project_room_requests WHERE room_id = ? AND client_id = ?")) {
            statement.setString(1, roomId);
            statement.setString(2, clientId);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next();
            }
        }
    }

    public View view(String roomId, Long before) {
        try (Connection connection = open()) {
            ProjectRoom room = get(connection, roomId);
            List<Request> requests = requests(connection, roomId, before == null ? Long.MAX_VALUE : before, PAGE_SIZE + 1);
            Long next = requests.size() > PAGE_SIZE ? requests.get(PAGE_SIZE - 1).getSequence() : null;
            return new View(room, requests.stream().limit(PAGE_SIZE).toList().reversed(), next);
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public List<Request> context(String roomId, String requestId) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT sequence FROM project_room_requests WHERE room_id = ? AND id = ?")) {
            statement.setString(1, roomId);
            statement.setString(2, requestId);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) throw notFound();
                return requests(connection, roomId, row.getLong(1) + 1, 16).reversed();
            }
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    private List<Request> requests(Connection connection, String roomId, long before, int limit) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT * FROM project_room_requests WHERE room_id = ? AND sequence < ? ORDER BY sequence DESC LIMIT ?
                """)) {
            statement.setString(1, roomId);
            statement.setLong(2, before);
            statement.setInt(3, limit);
            try (ResultSet rows = statement.executeQuery()) {
                List<Request> requests = new ArrayList<>();
                while (rows.next()) {
                    String requestId = rows.getString("id");
                    requests.add(new Request(requestId, rows.getLong("sequence"), rows.getString("text"),
                            rows.getLong("created_at"), requestSteps(connection, requestId)));
                }
                return requests;
            }
        }
    }

    private List<Step> requestSteps(Connection connection, String requestId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT " + STEP_COLUMNS + " FROM project_room_steps s LEFT JOIN agent_turns t ON t.id = s.turn_id"
                        + " WHERE s.request_id = ? ORDER BY s.position")) {
            statement.setString(1, requestId);
            return readSteps(statement);
        }
    }

    public List<Step> running() {
        return steps("""
                FROM project_room_steps s LEFT JOIN agent_turns t ON t.id = s.turn_id WHERE s.status = 'running'
                """);
    }

    public List<Step> next() {
        return steps("""
                FROM project_room_steps s
                JOIN project_room_requests r ON r.id = s.request_id LEFT JOIN agent_turns t ON t.id = s.turn_id
                WHERE s.status = 'queued'
                  AND NOT EXISTS (
                    SELECT 1 FROM project_room_steps other JOIN project_room_requests earlier ON earlier.id = other.request_id
                    LEFT JOIN agent_turns active ON active.id = other.turn_id
                    WHERE other.room_id = s.room_id AND (
                      other.status = 'running' OR active.status = 'running' OR
                      (other.status = 'queued' AND (earlier.sequence < r.sequence OR
                        (earlier.sequence = r.sequence AND other.position < s.position)))
                    )
                  )
                ORDER BY r.sequence, s.position
                LIMIT 20
                """);
    }

    private List<Step> steps(String query) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("SELECT " + STEP_COLUMNS + query)) {
            return readSteps(statement);
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    private List<Step> readSteps(PreparedStatement statement) throws SQLException {
        try (ResultSet rows = statement.executeQuery()) {
            List<Step> steps = new ArrayList<>();
            while (rows.next()) {
                steps.add(new Step(rows.getString("id"), rows.getString("request_id"), rows.getString("room_id"),
                        rows.getString("bot_id"), rows.getString("bot_name"), rows.getString("avatar"), rows.getString("color"),
                        rows.getString("thread_id"), rows.getString("turn_id"), rows.getString("displayed_status"),
                        rows.getString("displayed_answer"), rows.getString("displayed_error"), rows.getBoolean("detail_available")));
            }
            return steps;
        }
    }

    public static void claim(Connection connection, String stepId, String turnId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                UPDATE project_room_steps SET status = 'running', turn_id = ? WHERE id = ? AND status = 'queued'
                  AND NOT EXISTS (
                    SELECT 1 FROM project_room_steps s LEFT JOIN agent_turns t ON t.id = s.turn_id
                    WHERE s.room_id = project_room_steps.room_id AND (s.status = 'running' OR t.status = 'running')
                  )
                """)) {
            statement.setString(1, turnId);
            statement.setString(2, stepId);
            if (statement.executeUpdate() == 0) throw conflict("群任务状态已更新");
        }
    }

    public void finish(Step step, String status, String error) {
        write(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE project_room_steps SET status = ?, answer = ?, error = ?
                    WHERE id = ? AND status IN ('queued', 'running') AND turn_id IS ?
                    """)) {
                statement.setString(1, status);
                statement.setString(2, step.getAnswer());
                statement.setString(3, error);
                statement.setString(4, step.getId());
                statement.setString(5, step.getTurnId());
                statement.executeUpdate();
            }
            return null;
        });
    }

    public List<Step> stop(String roomId, String requestId) {
        return write(connection -> {
            try (PreparedStatement statement = connection.prepareStatement("""
                    UPDATE project_room_steps AS s
                    SET status = CASE COALESCE((SELECT status FROM agent_turns WHERE id = s.turn_id), 'queued')
                       WHEN 'completed' THEN 'completed' WHEN 'failed' THEN 'failed' ELSE 'cancelled' END,
                       answer = COALESCE((SELECT answer_text FROM agent_turns WHERE id = s.turn_id), s.answer)
                    WHERE s.room_id = ? AND s.request_id = ? AND s.status IN ('queued', 'running')
                    """)) {
                statement.setString(1, roomId);
                statement.setString(2, requestId);
                statement.executeUpdate();
            }
            List<Step> steps = requestSteps(connection, requestId);
            if (steps.isEmpty() || !roomId.equals(steps.getFirst().getRoomId())) throw notFound();
            return steps.stream().filter(step -> "cancelled".equals(step.getStatus()) && step.getTurnId() != null).toList();
        });
    }

    private ProjectRoom get(Connection connection, String id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT * FROM project_rooms WHERE id = ?")) {
            statement.setString(1, id);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) throw notFound();
                return readRoom(connection, row);
            }
        }
    }

    private ProjectRoom readRoom(Connection connection, ResultSet row) throws SQLException {
        String id = row.getString("id");
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT m.bot_id FROM project_room_members m JOIN bots b ON b.id = m.bot_id
                WHERE m.room_id = ? ORDER BY m.position
                """)) {
            statement.setString(1, id);
            try (ResultSet members = statement.executeQuery()) {
                List<String> ids = new ArrayList<>();
                while (members.next()) ids.add(members.getString(1));
                return new ProjectRoom(id, row.getString("name"), ids, row.getString("default_bot_id"),
                        row.getString("workspace_path"), row.getLong("revision"), row.getLong("updated_at"));
            }
        }
    }

    private Connection open() throws SQLException {
        return SqliteConnections.open(databaseUrl);
    }

    private <T> T write(Write<T> action) {
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            try {
                T result = action.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    private static ChatException failure(SQLException exception) {
        return new ChatException(ChatException.Reason.INTERNAL, "无法访问群聊数据：" + exception.getMessage());
    }

    private static ChatException conflict(String message) {
        return new ChatException(ChatException.Reason.CONFLICT, message);
    }

    private static ChatException notFound() {
        return new ChatException(ChatException.Reason.NOT_FOUND, "群聊或消息不存在");
    }

    @FunctionalInterface
    private interface Write<T> {
        T run(Connection connection) throws SQLException;
    }
}
