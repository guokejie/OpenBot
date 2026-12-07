package com.openbot.chat.repository;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import com.openbot.chat.domain.ChatException;
import com.openbot.common.persistence.SqliteConnections;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

@Repository
public class UsageRepository {

    private final String databaseUrl;

    public UsageRepository(@Value("${openbot.database-file:${user.home}/.openbot/openbot.db}") String file) {
        this.databaseUrl = "jdbc:sqlite:" + Path.of(file).toAbsolutePath().normalize();
    }

    static void initialize(Connection connection) throws SQLException {
        initializeBase(connection);
        initializeDetails(connection);
    }

    private static void initializeBase(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet tables = statement.executeQuery(
                     "SELECT 1 FROM sqlite_schema WHERE type = 'table' AND name = 'agent_usage'")) {
            if (tables.next()) {
                return;
            }
        }

        connection.setAutoCommit(false);
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE agent_usage (
                      turn_id TEXT PRIMARY KEY, thread_id TEXT NOT NULL, started_at INTEGER NOT NULL,
                      bot_id TEXT, bot_name TEXT, model_id TEXT,
                      input_tokens INTEGER NOT NULL, cached_input_tokens INTEGER NOT NULL, output_tokens INTEGER NOT NULL
                    )
                    """);
            statement.execute("CREATE INDEX agent_usage_start ON agent_usage(started_at)");
            statement.execute("""
                    INSERT INTO agent_usage
                    SELECT e.turn_id, e.thread_id, COALESCE(t.created_at, e.created_at),
                           NULL, NULL, NULL,
                           max(0, COALESCE(json_extract(e.data, '$.inputTokens'), json_extract(e.data, '$.input'), 0)),
                           max(0, COALESCE(json_extract(e.data, '$.cachedInputTokens'),
                               json_extract(e.data, '$.cachedInput'), json_extract(e.data, '$.cacheRead'), 0)),
                           max(0, COALESCE(json_extract(e.data, '$.outputTokens'), json_extract(e.data, '$.output'), 0))
                    FROM agent_events e
                    JOIN (SELECT max(id) AS id FROM agent_events WHERE type = 'turn.usage' GROUP BY turn_id) latest
                      ON e.id = latest.id
                    LEFT JOIN agent_turns t ON t.id = e.turn_id
                    """);
            statement.execute("""
                    CREATE TRIGGER agent_usage_snapshot AFTER INSERT ON agent_events
                    WHEN NEW.type = 'turn.usage'
                    BEGIN
                        INSERT INTO agent_usage
                        VALUES (
                          NEW.turn_id, NEW.thread_id,
                          COALESCE((SELECT created_at FROM agent_turns WHERE id = NEW.turn_id), NEW.created_at),
                          json_extract(NEW.data, '$.botId'), json_extract(NEW.data, '$.botName'),
                          json_extract(NEW.data, '$.modelId'),
                          max(0, COALESCE(json_extract(NEW.data, '$.inputTokens'), 0)),
                          max(0, COALESCE(json_extract(NEW.data, '$.cachedInputTokens'), 0)),
                          max(0, COALESCE(json_extract(NEW.data, '$.outputTokens'), 0))
                        )
                        ON CONFLICT(turn_id) DO UPDATE SET
                          input_tokens = excluded.input_tokens,
                          cached_input_tokens = excluded.cached_input_tokens,
                          output_tokens = excluded.output_tokens;
                    END
                    """);
            connection.commit();
        } catch (SQLException exception) {
            connection.rollback();
            throw exception;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    private static void initializeDetails(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet columns = statement.executeQuery(
                     "SELECT 1 FROM pragma_table_info('agent_usage') WHERE name = 'provider_id'")) {
            if (columns.next()) {
                return;
            }
        }
        connection.setAutoCommit(false);
        try (Statement statement = connection.createStatement()) {
            statement.execute("ALTER TABLE agent_usage ADD COLUMN provider_id TEXT");
            statement.execute("ALTER TABLE agent_usage ADD COLUMN origin TEXT");
            statement.execute("ALTER TABLE agent_usage ADD COLUMN outcome TEXT");
            statement.execute("ALTER TABLE agent_usage ADD COLUMN finished_at INTEGER");
            statement.execute("ALTER TABLE agent_usage ADD COLUMN reported_usd TEXT");
            statement.execute("ALTER TABLE agent_usage ADD COLUMN billing_kind TEXT");
            statement.execute("""
                    UPDATE agent_usage SET provider_id = 'codex' WHERE model_id IS NOT NULL
                    """);
            statement.execute("""
                    UPDATE agent_usage AS u SET
                        origin = CASE
                          WHEN t.unattended THEN 'automation'
                          WHEN t.delegation_source_turn_id IS NULL THEN 'manual'
                          WHEN source.thread_id = t.thread_id THEN 'review'
                          ELSE 'delegated' END,
                        outcome = t.status,
                        finished_at = CASE WHEN t.status <> 'running' THEN t.updated_at END
                    FROM agent_turns t LEFT JOIN agent_turns source ON source.id = t.delegation_source_turn_id
                    WHERE t.id = u.turn_id
                    """);
            statement.execute("DROP TRIGGER agent_usage_snapshot");
            statement.execute("""
                    CREATE TRIGGER agent_usage_snapshot AFTER INSERT ON agent_events
                    WHEN NEW.type = 'turn.usage'
                    BEGIN
                        INSERT INTO agent_usage (
                          turn_id, thread_id, started_at, bot_id, bot_name, model_id,
                          input_tokens, cached_input_tokens, output_tokens, provider_id, origin,
                          outcome, finished_at, reported_usd, billing_kind
                        ) VALUES (
                          NEW.turn_id, NEW.thread_id,
                          COALESCE((SELECT created_at FROM agent_turns WHERE id = NEW.turn_id), NEW.created_at),
                          json_extract(NEW.data, '$.botId'), json_extract(NEW.data, '$.botName'),
                          json_extract(NEW.data, '$.modelId'),
                          max(0, COALESCE(json_extract(NEW.data, '$.inputTokens'), 0)),
                          max(0, COALESCE(json_extract(NEW.data, '$.cachedInputTokens'), 0)),
                          max(0, COALESCE(json_extract(NEW.data, '$.outputTokens'), 0)),
                          json_extract(NEW.data, '$.providerId'), json_extract(NEW.data, '$.origin'),
                          (SELECT status FROM agent_turns WHERE id = NEW.turn_id),
                          (SELECT updated_at FROM agent_turns WHERE id = NEW.turn_id AND status <> 'running'),
                          CASE WHEN json_type(NEW.data, '$.reportedCostUsd') IN ('integer', 'real')
                             AND json_extract(NEW.data, '$.reportedCostUsd') >= 0
                            THEN json_extract(NEW.data, '$.reportedCostUsd') END,
                          CASE WHEN json_extract(NEW.data, '$.billingKind') IN ('metered', 'subscription')
                            THEN json_extract(NEW.data, '$.billingKind') END
                        )
                        ON CONFLICT(turn_id) DO UPDATE SET
                          input_tokens = excluded.input_tokens,
                          cached_input_tokens = excluded.cached_input_tokens,
                          output_tokens = excluded.output_tokens,
                          reported_usd = COALESCE(excluded.reported_usd, agent_usage.reported_usd),
                          billing_kind = COALESCE(excluded.billing_kind, agent_usage.billing_kind);
                    END
                    """);
            statement.execute("""
                    CREATE TRIGGER agent_usage_outcome AFTER UPDATE OF status ON agent_turns
                    WHEN OLD.status <> NEW.status AND NEW.status <> 'running'
                    BEGIN
                        UPDATE agent_usage SET outcome = NEW.status, finished_at = NEW.updated_at WHERE turn_id = NEW.id;
                    END
                    """);
            connection.commit();
        } catch (SQLException exception) {
            connection.rollback();
            throw exception;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    public List<Entry> find(long fromInclusive, long toExclusive) {
        return find(fromInclusive, toExclusive, -1, 0);
    }

    public List<Entry> find(long fromInclusive, long toExclusive, int limit, int offset) {
        try (Connection connection = SqliteConnections.open(databaseUrl);
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT u.turn_id, u.thread_id, u.started_at, u.finished_at, u.outcome,
                            COALESCE(u.bot_id, t.bot_id) AS bot_id, COALESCE(u.bot_name, b.name) AS bot_name,
                            u.model_id, u.provider_id, u.origin, u.reported_usd, u.billing_kind,
                            u.input_tokens, u.cached_input_tokens, u.output_tokens,
                            run.id IS NOT NULL AND t.id IS NOT NULL AND b.id IS NOT NULL AS trace_available
                     FROM agent_usage u
                     LEFT JOIN agent_turns run ON run.id = u.turn_id
                     LEFT JOIN bot_threads t ON t.id = u.thread_id
                     LEFT JOIN bots b ON b.id = COALESCE(u.bot_id, t.bot_id)
                     WHERE u.started_at >= ? AND u.started_at < ?
                     ORDER BY u.started_at DESC, u.turn_id DESC LIMIT ? OFFSET ?
                     """)) {
            statement.setLong(1, fromInclusive);
            statement.setLong(2, toExclusive);
            statement.setInt(3, limit);
            statement.setInt(4, offset);
            try (ResultSet rows = statement.executeQuery()) {
                List<Entry> entries = new ArrayList<>();
                while (rows.next()) {
                    long input = rows.getLong("input_tokens");
                    long finished = rows.getLong("finished_at");
                    Long finishedAt = rows.wasNull() ? null : finished;
                    entries.add(new Entry(rows.getString("turn_id"), rows.getString("thread_id"),
                            rows.getLong("started_at"), finishedAt, rows.getString("outcome"),
                            rows.getString("bot_id"), rows.getString("bot_name"), rows.getString("model_id"),
                            rows.getString("provider_id"), rows.getString("origin"), input,
                            Math.min(input, rows.getLong("cached_input_tokens")), rows.getLong("output_tokens"),
                            rows.getBigDecimal("reported_usd"), rows.getString("billing_kind"),
                            rows.getBoolean("trace_available")));
                }
                return entries;
            }
        } catch (SQLException exception) {
            throw new ChatException(ChatException.Reason.INTERNAL, "无法读取花费统计");
        }
    }

    @Getter
    @AllArgsConstructor
    public static final class Entry {
        private final String turnId;
        private final String threadId;
        private final long startedAt;
        private final Long finishedAt;
        private final String outcome;
        private final String botId;
        private final String botName;
        private final String modelId;
        private final String providerId;
        private final String origin;
        private final long inputTokens;
        private final long cachedInputTokens;
        private final long outputTokens;
        private final BigDecimal reportedUsd;
        private final String billingKind;
        private final boolean traceAvailable;
    }
}
