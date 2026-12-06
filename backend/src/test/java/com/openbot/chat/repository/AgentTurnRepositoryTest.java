package com.openbot.chat.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.chat.domain.AgentEventRecord;
import com.openbot.chat.domain.AgentTurnRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AgentTurnRepositoryTest {

    @TempDir
    Path temp;

    @Test
    void persistsActiveTurnsAndReplaysEventsAfterACursor() {
        AgentTurnRepository repository = repository();
        AgentTurnRecord turn = repository.create("turn-1", "thread-1", null, 10);
        repository.appendAnswer(turn.getId(), "你");
        repository.appendAnswer(turn.getId(), "好");
        AgentEventRecord first = repository.appendEvent(
                turn.getId(),
                turn.getThreadId(),
                "tool.started",
                Map.of("tool", "读取文件"),
                11
        );
        AgentEventRecord second = repository.appendEvent(
                turn.getId(),
                turn.getThreadId(),
                "assistant.delta",
                Map.of("delta", "你好"),
                12
        );

        assertThat(repository.active("thread-1")).isPresent()
                .get()
                .extracting(AgentTurnRecord::getAnswerText)
                .isEqualTo("你好");
        assertThat(repository.events("thread-1", first.getId()))
                .extracting(AgentEventRecord::getId)
                .containsExactly(second.getId());
        assertThat(repository.visibleEvents("thread-1"))
                .extracting(AgentEventRecord::getType)
                .containsExactly("tool.started");
    }

    @Test
    void finishesAnInterruptedTurnOnStartup() {
        AgentTurnRepository first = repository();
        first.create("turn-1", "thread-1", null, 10);

        AgentTurnRepository reopened = repository();

        assertThat(reopened.active("thread-1")).isEmpty();
        assertThat(repository().eventsForTurn("thread-1", "turn-1"))
                .extracting(AgentEventRecord::getType).containsExactly("turn.failed");
        assertThat(reopened.find("turn-1")).isPresent()
                .get()
                .satisfies(turn -> {
                    assertThat(turn.getStatus()).isEqualTo("failed");
                    assertThat(turn.getError()).contains("服务重启");
                });
    }

    @Test
    void addsReceiptColumnsToAnExistingTurnDatabase() throws Exception {
        Path database = temp.resolve("legacy.db");
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
             Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE agent_turns (
                      id TEXT PRIMARY KEY,
                      thread_id TEXT NOT NULL,
                      status TEXT NOT NULL,
                      native_session_id TEXT,
                      answer_text TEXT NOT NULL DEFAULT '',
                      error TEXT,
                      created_at INTEGER NOT NULL,
                      updated_at INTEGER NOT NULL
                    )
                    """);
            statement.execute("""
                    INSERT INTO agent_turns
                    (id, thread_id, status, native_session_id, answer_text, error, created_at, updated_at)
                    VALUES ('turn-1', 'thread-1', 'completed', NULL, '旧回复', NULL, 1, 2)
                    """);
        }

        AgentTurnRepository repository = new AgentTurnRepository(database.toString(), new ObjectMapper());

        assertThat(repository.find("turn-1")).isPresent()
                .get()
                .satisfies(turn -> {
                    assertThat(turn.getPromptText()).isEmpty();
                    assertThat(turn.getRetryOf()).isNull();
                });
    }

    private AgentTurnRepository repository() {
        return new AgentTurnRepository(
                temp.resolve("openbot.db").toString(),
                new ObjectMapper()
        );
    }
}
