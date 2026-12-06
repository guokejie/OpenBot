package com.openbot.schedule.repository;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.openbot.chat.domain.ChatException;
import com.openbot.common.persistence.SqliteConnections;
import com.openbot.schedule.domain.ScheduleRunRecord;
import com.openbot.schedule.domain.ScheduledTaskRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

@Repository
public class ScheduledTaskRepository {

    private static final String SCHEMA = """
            CREATE TABLE IF NOT EXISTS scheduled_tasks (
              id TEXT PRIMARY KEY,
              bot_id TEXT NOT NULL,
              name TEXT NOT NULL,
              prompt TEXT NOT NULL,
              workspace_path TEXT,
              kind TEXT NOT NULL,
              run_at TEXT,
              time_of_day TEXT,
              weekday INTEGER,
              cron_expression TEXT,
              event_type TEXT,
              payload_filter TEXT,
              trigger_token TEXT,
              timezone TEXT NOT NULL,
              enabled INTEGER NOT NULL DEFAULT 0,
              next_run_at INTEGER,
              last_run_at INTEGER,
              created_at INTEGER NOT NULL,
              updated_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS schedule_runs (
              id TEXT PRIMARY KEY,
              schedule_id TEXT NOT NULL,
              bot_id TEXT NOT NULL,
              thread_id TEXT,
              turn_id TEXT,
              status TEXT NOT NULL,
              trigger_source TEXT NOT NULL DEFAULT 'schedule',
              trigger_payload TEXT,
              delivery_id TEXT,
              scheduled_for INTEGER NOT NULL,
              started_at INTEGER NOT NULL,
              finished_at INTEGER,
              error TEXT
            );
            CREATE INDEX IF NOT EXISTS scheduled_tasks_due
              ON scheduled_tasks(enabled, next_run_at);
            CREATE INDEX IF NOT EXISTS schedule_runs_schedule
              ON schedule_runs(schedule_id, started_at DESC);
            """;

    private final String databaseUrl;

    public ScheduledTaskRepository(
            @Value("${openbot.database-file:${user.home}/.openbot/openbot.db}") String databaseFile
    ) {
        Path file = Path.of(databaseFile).toAbsolutePath().normalize();
        try {
            Path parent = file.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            databaseUrl = "jdbc:sqlite:" + file;
            SqliteConnections.enableWal(databaseUrl);
            initialize();
        } catch (Exception exception) {
            throw new IllegalStateException("无法初始化自动化数据库", exception);
        }
    }

    public List<ScheduledTaskRecord> list(String botId) {
        String sql = "SELECT * FROM scheduled_tasks WHERE bot_id = ? ORDER BY created_at, id";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, botId);
            try (ResultSet rows = statement.executeQuery()) {
                List<ScheduledTaskRecord> tasks = new ArrayList<>();
                while (rows.next()) {
                    tasks.add(readTask(rows));
                }
                return tasks;
            }
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public Optional<ScheduledTaskRecord> find(String id) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT * FROM scheduled_tasks WHERE id = ?")) {
            statement.setString(1, id);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(readTask(row)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public Optional<ScheduledTaskRecord> findByTriggerToken(String token) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT * FROM scheduled_tasks WHERE trigger_token = ?")) {
            statement.setString(1, token);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(readTask(row)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public ScheduledTaskRecord create(ScheduledTaskRecord task) {
        String sql = """
                INSERT INTO scheduled_tasks
                (id, bot_id, name, prompt, workspace_path, kind, run_at, time_of_day, weekday, cron_expression,
                 event_type, payload_filter, trigger_token, timezone, enabled, next_run_at, last_run_at,
                 created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            bindTask(statement, task);
            statement.executeUpdate();
            return task;
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public ScheduledTaskRecord update(ScheduledTaskRecord task) {
        String sql = """
                UPDATE scheduled_tasks SET name = ?, prompt = ?, workspace_path = ?, kind = ?, run_at = ?,
                  time_of_day = ?, weekday = ?, cron_expression = ?, event_type = ?, payload_filter = ?,
                  trigger_token = ?, timezone = ?, enabled = ?, next_run_at = ?, last_run_at = ?,
                  updated_at = ? WHERE id = ?
                """;
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, task.getName());
            statement.setString(2, task.getPrompt());
            statement.setString(3, task.getWorkspacePath());
            statement.setString(4, task.getKind());
            statement.setString(5, task.getRunAt());
            statement.setString(6, task.getTimeOfDay());
            setNullableInt(statement, 7, task.getWeekday());
            statement.setString(8, task.getCronExpression());
            statement.setString(9, task.getEventType());
            statement.setString(10, task.getPayloadFilter());
            statement.setString(11, task.getTriggerToken());
            statement.setString(12, task.getTimezone());
            statement.setInt(13, task.isEnabled() ? 1 : 0);
            setNullableLong(statement, 14, task.getNextRunAt());
            setNullableLong(statement, 15, task.getLastRunAt());
            statement.setLong(16, task.getUpdatedAt());
            statement.setString(17, task.getId());
            if (statement.executeUpdate() == 0) {
                throw new ChatException(ChatException.Reason.NOT_FOUND, "自动化不存在");
            }
            return task;
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public void delete(String id) {
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            try (PreparedStatement runs = connection.prepareStatement(
                    "DELETE FROM schedule_runs WHERE schedule_id = ?")) {
                runs.setString(1, id);
                runs.executeUpdate();
            }
            try (PreparedStatement task = connection.prepareStatement(
                    "DELETE FROM scheduled_tasks WHERE id = ?")) {
                task.setString(1, id);
                task.executeUpdate();
            }
            connection.commit();
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public void deleteForBot(String botId) {
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            try (PreparedStatement runs = connection.prepareStatement(
                    "DELETE FROM schedule_runs WHERE bot_id = ?")) {
                runs.setString(1, botId);
                runs.executeUpdate();
            }
            try (PreparedStatement tasks = connection.prepareStatement(
                    "DELETE FROM scheduled_tasks WHERE bot_id = ?")) {
                tasks.setString(1, botId);
                tasks.executeUpdate();
            }
            connection.commit();
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public List<ScheduledTaskRecord> due(long now, int limit) {
        String sql = """
                SELECT * FROM scheduled_tasks
                WHERE enabled = 1 AND next_run_at IS NOT NULL AND next_run_at <= ?
                ORDER BY next_run_at, id LIMIT ?
                """;
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, now);
            statement.setInt(2, limit);
            try (ResultSet rows = statement.executeQuery()) {
                List<ScheduledTaskRecord> tasks = new ArrayList<>();
                while (rows.next()) {
                    tasks.add(readTask(rows));
                }
                return tasks;
            }
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public boolean claim(String id, long scheduledFor, Long nextRunAt, boolean disable) {
        String sql = """
                UPDATE scheduled_tasks SET next_run_at = ?, last_run_at = ?, updated_at = ?,
                  enabled = CASE WHEN ? = 1 THEN 0 ELSE enabled END
                WHERE id = ? AND enabled = 1 AND next_run_at = ?
                """;
        long now = System.currentTimeMillis();
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            setNullableLong(statement, 1, nextRunAt);
            statement.setLong(2, scheduledFor);
            statement.setLong(3, now);
            statement.setInt(4, disable ? 1 : 0);
            statement.setString(5, id);
            statement.setLong(6, scheduledFor);
            return statement.executeUpdate() == 1;
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public boolean hasRunning(String scheduleId) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT 1 FROM schedule_runs WHERE schedule_id = ? "
                             + "AND status IN ('starting', 'running', 'waiting') LIMIT 1")) {
            statement.setString(1, scheduleId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next();
            }
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public ScheduleRunRecord createRun(ScheduleRunRecord run) {
        String sql = """
                INSERT INTO schedule_runs
                (id, schedule_id, bot_id, thread_id, turn_id, status, trigger_source, trigger_payload,
                 delivery_id, scheduled_for, started_at, finished_at, error)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, run.getId());
            statement.setString(2, run.getScheduleId());
            statement.setString(3, run.getBotId());
            statement.setString(4, run.getThreadId());
            statement.setString(5, run.getTurnId());
            statement.setString(6, run.getStatus());
            statement.setString(7, run.getTriggerSource());
            statement.setString(8, run.getTriggerPayload());
            statement.setString(9, run.getDeliveryId());
            statement.setLong(10, run.getScheduledFor());
            statement.setLong(11, run.getStartedAt());
            setNullableLong(statement, 12, run.getFinishedAt());
            statement.setString(13, run.getError());
            statement.executeUpdate();
            return run;
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public void startRun(String runId, String threadId, String turnId) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE schedule_runs SET thread_id = ?, turn_id = ?, "
                             + "status = CASE WHEN status IN ('starting', 'manual') THEN 'running' ELSE status END "
                             + "WHERE id = ?")) {
            statement.setString(1, threadId);
            statement.setString(2, turnId);
            statement.setString(3, runId);
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public void finishRun(String runId, String status, String error) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE schedule_runs SET status = ?, error = ?, finished_at = ? WHERE id = ?")) {
            statement.setString(1, status);
            statement.setString(2, error);
            statement.setLong(3, System.currentTimeMillis());
            statement.setString(4, runId);
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public void updateRunStatus(String runId, String status, String error) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE schedule_runs SET status = ?, error = ? WHERE id = ? "
                             + "AND status NOT IN ('completed', 'failed', 'cancelled', 'missed')")) {
            statement.setString(1, status);
            statement.setString(2, error);
            statement.setString(3, runId);
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public List<ScheduleRunRecord> runs(String scheduleId, int limit) {
        String sql = "SELECT * FROM schedule_runs WHERE schedule_id = ? ORDER BY started_at DESC, id DESC LIMIT ?";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, scheduleId);
            statement.setInt(2, limit);
            try (ResultSet rows = statement.executeQuery()) {
                List<ScheduleRunRecord> runs = new ArrayList<>();
                while (rows.next()) {
                    runs.add(readRun(rows));
                }
                return runs;
            }
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public Optional<ScheduleRunRecord> findRun(String runId) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT * FROM schedule_runs WHERE id = ?")) {
            statement.setString(1, runId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(readRun(row)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public Optional<ScheduleRunRecord> findRunByDelivery(String scheduleId, String deliveryId) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT * FROM schedule_runs WHERE schedule_id = ? AND delivery_id = ?")) {
            statement.setString(1, scheduleId);
            statement.setString(2, deliveryId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? Optional.of(readRun(row)) : Optional.empty();
            }
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public List<ScheduleRunRecord> queuedRuns(int limit) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT * FROM schedule_runs WHERE status = 'queued' ORDER BY started_at, id LIMIT ?")) {
            statement.setInt(1, limit);
            try (ResultSet rows = statement.executeQuery()) {
                List<ScheduleRunRecord> runs = new ArrayList<>();
                while (rows.next()) {
                    runs.add(readRun(rows));
                }
                return runs;
            }
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public int queuedCount(String scheduleId) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT COUNT(*) FROM schedule_runs WHERE schedule_id = ? AND status = 'queued'")) {
            statement.setString(1, scheduleId);
            try (ResultSet row = statement.executeQuery()) {
                row.next();
                return row.getInt(1);
            }
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public boolean claimQueuedRun(String runId) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE schedule_runs SET status = 'starting' WHERE id = ? AND status = 'queued'")) {
            statement.setString(1, runId);
            return statement.executeUpdate() == 1;
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public void markTriggered(String scheduleId, long when) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE scheduled_tasks SET last_run_at = ?, updated_at = ? WHERE id = ?")) {
            statement.setLong(1, when);
            statement.setLong(2, when);
            statement.setString(3, scheduleId);
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    private void initialize() throws SQLException {
        try (Connection connection = open(); Statement statement = connection.createStatement()) {
            for (String sql : SCHEMA.split(";")) {
                if (!sql.isBlank()) {
                    statement.execute(sql);
                }
            }
            ensureColumn(connection, "scheduled_tasks", "run_at", "TEXT");
            ensureColumn(connection, "scheduled_tasks", "event_type", "TEXT");
            ensureColumn(connection, "scheduled_tasks", "payload_filter", "TEXT");
            ensureColumn(connection, "scheduled_tasks", "trigger_token", "TEXT");
            ensureColumn(connection, "schedule_runs", "trigger_source", "TEXT NOT NULL DEFAULT 'schedule'");
            ensureColumn(connection, "schedule_runs", "trigger_payload", "TEXT");
            ensureColumn(connection, "schedule_runs", "delivery_id", "TEXT");
            statement.execute("CREATE UNIQUE INDEX IF NOT EXISTS scheduled_tasks_trigger_token "
                    + "ON scheduled_tasks(trigger_token) WHERE trigger_token IS NOT NULL");
            statement.execute("CREATE UNIQUE INDEX IF NOT EXISTS schedule_runs_delivery "
                    + "ON schedule_runs(schedule_id, delivery_id) WHERE delivery_id IS NOT NULL");
            statement.executeUpdate(
                    "UPDATE schedule_runs SET status = 'failed', error = "
                            + "'OpenBot 服务重启，自动化运行已中断', finished_at = "
                            + System.currentTimeMillis()
                            + " WHERE status IN ('starting', 'running', 'waiting')"
            );
        }
    }

    private static void bindTask(PreparedStatement statement, ScheduledTaskRecord task) throws SQLException {
        statement.setString(1, task.getId());
        statement.setString(2, task.getBotId());
        statement.setString(3, task.getName());
        statement.setString(4, task.getPrompt());
        statement.setString(5, task.getWorkspacePath());
        statement.setString(6, task.getKind());
        statement.setString(7, task.getRunAt());
        statement.setString(8, task.getTimeOfDay());
        setNullableInt(statement, 9, task.getWeekday());
        statement.setString(10, task.getCronExpression());
        statement.setString(11, task.getEventType());
        statement.setString(12, task.getPayloadFilter());
        statement.setString(13, task.getTriggerToken());
        statement.setString(14, task.getTimezone());
        statement.setInt(15, task.isEnabled() ? 1 : 0);
        setNullableLong(statement, 16, task.getNextRunAt());
        setNullableLong(statement, 17, task.getLastRunAt());
        statement.setLong(18, task.getCreatedAt());
        statement.setLong(19, task.getUpdatedAt());
    }

    private ScheduledTaskRecord readTask(ResultSet row) throws SQLException {
        int weekday = row.getInt("weekday");
        Integer nullableWeekday = row.wasNull() ? null : weekday;
        long next = row.getLong("next_run_at");
        Long nextRunAt = row.wasNull() ? null : next;
        long last = row.getLong("last_run_at");
        Long lastRunAt = row.wasNull() ? null : last;
        return new ScheduledTaskRecord(
                row.getString("id"),
                row.getString("bot_id"),
                row.getString("name"),
                row.getString("prompt"),
                row.getString("workspace_path"),
                row.getString("kind"),
                row.getString("run_at"),
                row.getString("time_of_day"),
                nullableWeekday,
                row.getString("cron_expression"),
                row.getString("event_type"),
                row.getString("payload_filter"),
                row.getString("trigger_token"),
                row.getString("timezone"),
                row.getInt("enabled") != 0,
                nextRunAt,
                lastRunAt,
                row.getLong("created_at"),
                row.getLong("updated_at")
        );
    }

    private ScheduleRunRecord readRun(ResultSet row) throws SQLException {
        long finished = row.getLong("finished_at");
        Long finishedAt = row.wasNull() ? null : finished;
        return new ScheduleRunRecord(
                row.getString("id"),
                row.getString("schedule_id"),
                row.getString("bot_id"),
                row.getString("thread_id"),
                row.getString("turn_id"),
                row.getString("status"),
                row.getString("trigger_source"),
                row.getString("trigger_payload"),
                row.getString("delivery_id"),
                row.getLong("scheduled_for"),
                row.getLong("started_at"),
                finishedAt,
                row.getString("error")
        );
    }

    private static void setNullableLong(PreparedStatement statement, int index, Long value) throws SQLException {
        if (value == null) {
            statement.setNull(index, Types.INTEGER);
        } else {
            statement.setLong(index, value);
        }
    }

    private static void setNullableInt(PreparedStatement statement, int index, Integer value) throws SQLException {
        if (value == null) {
            statement.setNull(index, Types.INTEGER);
        } else {
            statement.setInt(index, value);
        }
    }

    private static void ensureColumn(
            Connection connection,
            String table,
            String column,
            String definition
    ) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("PRAGMA table_info(" + table + ")");
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                if (column.equalsIgnoreCase(rows.getString("name"))) {
                    return;
                }
            }
        }
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
        }
    }

    private Connection open() throws SQLException {
        return SqliteConnections.open(databaseUrl);
    }

    private static ChatException failure(SQLException exception) {
        return new ChatException(ChatException.Reason.INTERNAL, "无法访问自动化数据：" + exception.getMessage());
    }
}
