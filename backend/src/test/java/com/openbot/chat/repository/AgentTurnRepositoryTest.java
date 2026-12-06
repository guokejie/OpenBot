package com.openbot.chat.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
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
        assertThat(reopened.find("turn-1")).isPresent()
                .get()
                .satisfies(turn -> {
                    assertThat(turn.getStatus()).isEqualTo("failed");
                    assertThat(turn.getError()).contains("服务重启");
                });
    }

    private AgentTurnRepository repository() {
        return new AgentTurnRepository(
                temp.resolve("openbot.db").toString(),
                new ObjectMapper()
        );
    }
}
