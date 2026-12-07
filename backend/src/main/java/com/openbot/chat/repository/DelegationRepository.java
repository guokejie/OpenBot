package com.openbot.chat.repository;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Objects;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.chat.domain.AgentEventRecord;
import com.openbot.chat.domain.AgentTurnRecord;
import com.openbot.chat.domain.ChatException;
import com.openbot.chat.domain.ChatThreadRecord;
import com.openbot.common.persistence.SqliteConnections;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

@Repository
public class DelegationRepository {

    static final String SCHEMA = """
            CREATE TABLE IF NOT EXISTS delegation_batches (
              id TEXT PRIMARY KEY, request_id TEXT NOT NULL UNIQUE,
              source_thread TEXT NOT NULL, source_bot TEXT NOT NULL,
              status TEXT NOT NULL DEFAULT 'active', review_turn TEXT,
              review_attempts INTEGER NOT NULL DEFAULT 0
            );
            CREATE TABLE IF NOT EXISTS delegation_jobs (
              id TEXT PRIMARY KEY, batch_id TEXT NOT NULL,
              bot_id TEXT NOT NULL, bot_name TEXT NOT NULL, thread_id TEXT NOT NULL,
              task TEXT NOT NULL, input_files TEXT NOT NULL,
              status TEXT NOT NULL DEFAULT 'queued', turn_id TEXT,
              attempts INTEGER NOT NULL DEFAULT 0, error TEXT
            );
            CREATE INDEX IF NOT EXISTS delegation_jobs_by_batch ON delegation_jobs(batch_id);
            """;

    private final String databaseUrl;
    private final ObjectMapper json;

    public DelegationRepository(@Value("${openbot.database-file:${user.home}/.openbot/openbot.db}") String file,
                                ObjectMapper json) {
        this.databaseUrl = "jdbc:sqlite:" + Path.of(file).toAbsolutePath().normalize();
        this.json = json;
    }

    public List<AgentEventRecord> enqueue(AgentTurnRecord source, String botId, List<Assignment> assignments) {
        return transaction(connection -> {
            try (PreparedStatement insert = connection.prepareStatement("""
                    INSERT INTO delegation_batches(id, request_id, source_thread, source_bot)
                    SELECT id, user_message_id, thread_id, ? FROM agent_turns
                    WHERE id = ? AND status = 'running' AND user_message_id IS NOT NULL
                    ON CONFLICT(request_id) DO NOTHING
                    """)) {
                insert.setString(1, botId);
                insert.setString(2, source.getId());
                if (insert.executeUpdate() == 0) {
                    throw conflict("这个回合已结束或原任务已经委派，请查看原会话的委派记录");
                }
            }
            List<AgentEventRecord> events = new ArrayList<>();
            long now = System.currentTimeMillis();
            for (Assignment assignment : assignments) {
                ChatThreadRecord thread = new ChatThreadRecord(UUID.randomUUID().toString(), assignment.botId,
                        assignment.title, null, null, false, now, now);
                ChatRepository.insertThread(connection, thread);
                try (PreparedStatement insert = connection.prepareStatement("""
                        INSERT INTO delegation_jobs(id, batch_id, bot_id, bot_name, thread_id, task, input_files)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """)) {
                    insert.setString(1, UUID.randomUUID().toString());
                    insert.setString(2, source.getId());
                    insert.setString(3, assignment.botId);
                    insert.setString(4, assignment.botName);
                    insert.setString(5, thread.getId());
                    insert.setString(6, assignment.task);
                    insert.setString(7, json.valueToTree(assignment.fileIds).toString());
                    insert.executeUpdate();
                }
                events.add(event(connection, source.getId(), source.getThreadId(), "delegation.started",
                        Map.of("botId", assignment.botId, "botName", assignment.botName,
                                "threadId", thread.getId(), "task", assignment.task)));
            }
            return events;
        });
    }

    public List<Batch> activeBatches() {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT * FROM delegation_batches WHERE status IN ('active', 'reviewing') ORDER BY rowid
                     """);
             ResultSet rows = statement.executeQuery()) {
            List<Batch> batches = new ArrayList<>();
            while (rows.next()) {
                batches.add(new Batch(rows.getString("id"), rows.getString("request_id"),
                        rows.getString("source_thread"), rows.getString("source_bot"),
                        rows.getString("status"), rows.getString("review_turn"), rows.getInt("review_attempts")));
            }
            return batches;
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public List<Job> jobs(String batchId) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT * FROM delegation_jobs WHERE batch_id = ? ORDER BY rowid
                     """)) {
            statement.setString(1, batchId);
            try (ResultSet rows = statement.executeQuery()) {
                List<Job> jobs = new ArrayList<>();
                while (rows.next()) {
                    jobs.add(new Job(rows.getString("id"), rows.getString("bot_id"), rows.getString("bot_name"),
                            rows.getString("thread_id"), rows.getString("task"), files(rows.getString("input_files")),
                            rows.getString("status"), rows.getString("turn_id"), rows.getInt("attempts"),
                            rows.getString("error")));
                }
                return jobs;
            }
        } catch (SQLException exception) {
            throw failure(exception);
        }
    }

    public static void claimTurn(Connection connection, TrackedTurn tracking, String turnId) throws SQLException {
        String sql = tracking.jobId == null ? """
                UPDATE delegation_batches SET status = 'reviewing', review_turn = ?, review_attempts = review_attempts + 1
                WHERE id = ? AND status IN ('active', 'reviewing') AND review_turn IS ?
                AND EXISTS (SELECT 1 FROM agent_turns s WHERE s.id = delegation_batches.id AND s.status <> 'cancelled')
                """ : """
                UPDATE delegation_jobs SET status = 'running', turn_id = ?, attempts = attempts + 1
                WHERE id = ? AND status IN ('queued', 'running') AND turn_id IS ?
                AND EXISTS (SELECT 1 FROM delegation_batches b JOIN agent_turns s ON s.id = b.id
                            WHERE b.id = batch_id AND b.status = 'active' AND s.status <> 'cancelled')
                AND NOT EXISTS (
                    SELECT 1 FROM delegation_jobs other JOIN agent_turns t ON t.id = other.turn_id
                    WHERE other.bot_id = delegation_jobs.bot_id AND t.status = 'running'
                )
                """;
        try (PreparedStatement update = connection.prepareStatement(sql)) {
            update.setString(1, turnId);
            update.setString(2, tracking.jobId == null ? tracking.batchId : tracking.jobId);
            update.setString(3, tracking.previousTurnId);
            if (update.executeUpdate() != 1) {
                throw conflict("委派状态已更新");
            }
        }
    }

    public AgentEventRecord finishJob(Batch batch, Job job, String status, String error, String answer) {
        return transaction(connection -> {
            try (PreparedStatement update = connection.prepareStatement("""
                    UPDATE delegation_jobs SET status = ?, error = ?
                    WHERE id = ? AND status IN ('queued', 'running') AND turn_id IS ?
                    AND EXISTS (SELECT 1 FROM delegation_batches WHERE id = ? AND status = 'active')
                    """)) {
                update.setString(1, status);
                update.setString(2, error);
                update.setString(3, job.id);
                update.setString(4, job.turnId);
                update.setString(5, batch.id);
                return update.executeUpdate() == 1 ? jobEvent(connection, batch.id, batch.threadId, job.threadId,
                        status, error, answer) : null;
            }
        });
    }

    public AgentEventRecord finishReview(Batch batch, String error) {
        return transaction(connection -> {
            try (PreparedStatement update = connection.prepareStatement("""
                    UPDATE delegation_batches SET status = 'done'
                    WHERE id = ? AND status IN ('active', 'reviewing') AND review_turn IS ?
                    """)) {
                update.setString(1, batch.id);
                update.setString(2, batch.reviewTurnId);
                if (update.executeUpdate() != 1) {
                    return null;
                }
                return event(connection, batch.id, batch.threadId, "delegation.review_finished",
                        error == null ? Map.of("status", "completed") : Map.of("status", "failed", "error", error));
            }
        });
    }

    public Stop cancel(String sourceId, String threadId) {
        return transaction(connection -> {
            String reviewTurnId;
            try (PreparedStatement update = connection.prepareStatement("""
                    UPDATE delegation_batches SET status = 'cancelled'
                    WHERE id = ? AND source_thread = ? AND status IN ('active', 'reviewing')
                    RETURNING review_turn
                    """)) {
                update.setString(1, sourceId);
                update.setString(2, threadId);
                try (ResultSet rows = update.executeQuery()) {
                    if (!rows.next()) {
                        return new Stop(List.of(), List.of());
                    }
                    reviewTurnId = rows.getString("review_turn");
                }
            }
            List<AgentEventRecord> events = new ArrayList<>();
            List<String> turns = new ArrayList<>();
            if (reviewTurnId != null) {
                turns.add(reviewTurnId);
            }
            try (PreparedStatement update = connection.prepareStatement("""
                    UPDATE delegation_jobs SET status = 'cancelled'
                    WHERE batch_id = ? AND status IN ('queued', 'running')
                    RETURNING thread_id, turn_id
                    """)) {
                update.setString(1, sourceId);
                try (ResultSet rows = update.executeQuery()) {
                    while (rows.next()) {
                        String turnId = rows.getString("turn_id");
                        if (turnId != null) {
                            turns.add(turnId);
                        }
                        events.add(jobEvent(connection, sourceId, threadId, rows.getString("thread_id"),
                                "cancelled", null, null));
                    }
                }
            }
            AgentEventRecord event = event(connection, sourceId, threadId, "delegation.review_finished",
                    Map.of("status", "cancelled"));
            if (event != null) {
                events.add(event);
            }
            return new Stop(turns, events.stream().filter(Objects::nonNull).toList());
        });
    }

    private AgentEventRecord jobEvent(Connection connection, String sourceId, String threadId,
                                      String childThread, String status, String error, String answer) throws SQLException {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("threadId", childThread);
        data.put("status", status);
        if (error != null) {
            data.put("error", error);
        }
        if (answer != null && !answer.isBlank()) {
            data.put("answer", answer);
        }
        return event(connection, sourceId, threadId, "delegation.finished", data);
    }

    private AgentEventRecord event(Connection connection, String sourceId, String threadId,
                                   String type, Map<String, Object> data) throws SQLException {
        long now = System.currentTimeMillis();
        try (PreparedStatement insert = connection.prepareStatement("""
                INSERT INTO agent_events(turn_id, thread_id, type, data, created_at)
                SELECT id, thread_id, ?, ?, ? FROM agent_turns WHERE id = ? AND thread_id = ?
                RETURNING id
                """)) {
            insert.setString(1, type);
            insert.setString(2, json.valueToTree(data).toString());
            insert.setLong(3, now);
            insert.setString(4, sourceId);
            insert.setString(5, threadId);
            try (ResultSet row = insert.executeQuery()) {
                return row.next() ? new AgentEventRecord(row.getLong(1), sourceId, threadId, type,
                        data, now)
                        : null;
            }
        }
    }

    private List<String> files(String value) {
        try {
            return json.readerForListOf(String.class).readValue(value);
        } catch (com.fasterxml.jackson.core.JsonProcessingException exception) {
            throw new IllegalStateException("无法读取委派文件清单", exception);
        }
    }

    private Connection open() throws SQLException {
        return SqliteConnections.open(databaseUrl);
    }

    private <T> T transaction(Write<T> write) {
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            try {
                T result = write.apply(connection);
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
        return new ChatException(ChatException.Reason.INTERNAL, "无法访问委派队列：" + exception.getMessage());
    }

    private static ChatException conflict(String message) {
        return new ChatException(ChatException.Reason.CONFLICT, message);
    }

    @FunctionalInterface
    private interface Write<T> {
        T apply(Connection connection) throws SQLException;
    }

    @Getter
    @AllArgsConstructor
    public static final class Assignment {
        private final String botId;
        private final String botName;
        private final String title;
        private final String task;
        private final List<String> fileIds;
    }

    @Getter
    @AllArgsConstructor
    public static final class Batch {
        private final String id;
        private final String requestId;
        private final String threadId;
        private final String botId;
        private final String status;
        private final String reviewTurnId;
        private final int reviewAttempts;
    }

    @Getter
    @AllArgsConstructor
    public static final class Job {
        private final String id;
        private final String botId;
        private final String botName;
        private final String threadId;
        private final String task;
        private final List<String> fileIds;
        private final String status;
        private final String turnId;
        private final int attempts;
        private final String error;
    }

    @Getter
    @AllArgsConstructor
    public static final class TrackedTurn {
        private final String batchId;
        private final String jobId;
        private final String previousTurnId;
    }

    @Getter
    @AllArgsConstructor
    public static final class Stop {
        private final List<String> turnIds;
        private final List<AgentEventRecord> events;
    }
}
