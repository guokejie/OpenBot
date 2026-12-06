package com.openbot.bot.memory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import com.openbot.bot.domain.BotRecord;
import com.openbot.bot.repository.BotMemoryStore;
import com.openbot.bot.service.BotService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MemoryCaptureServiceTest {

    @TempDir
    Path temp;

    @Test
    void extractsTopicsAfterTheConfiguredTurnThresholdAndJournalsTheWrite() {
        BotMemoryStore memory = new BotMemoryStore(temp.resolve("memory").toString());
        BotService bots = mock(BotService.class);
        when(bots.get("bot-1")).thenReturn(new BotRecord(
                "bot-1", "产品助理", "", "", "🤖", "#e7ebf7",
                "codex", "gpt-6.2-sol", false, false, Map.of(), 1, 1
        ));
        AtomicReference<String> received = new AtomicReference<>();
        MemoryCaptureService service = new MemoryCaptureService(
                memory,
                bots,
                (model, prompt) -> {
                    received.set(prompt);
                    return """
                            [{"text":"The person prefers weekly reports by paid amount",
                              "kind":"preference","evidence":"周报按实收金额",
                              "confidence":0.94,"topic":"reports","topicTitle":"周报"}]
                            """;
                },
                true,
                120_000,
                1
        );
        try {
            service.noteTurn(
                    "bot-1",
                    "thread-1",
                    "销售复盘",
                    "周报按实收金额统计，以后都这样。",
                    "好的，我会采用实收金额。",
                    "turn-1"
            );
            service.awaitIdle();

            assertThat(received.get()).contains("周报按实收金额统计").contains("Current MEMORY.md");
            assertThat(memory.topic("bot-1", "reports").getText()).contains("paid amount");
            assertThat(memory.journal("bot-1"))
                    .anySatisfy(entry -> {
                        assertThat(entry.getActor()).isEqualTo("upkeep");
                        assertThat(entry.getPath()).isEqualTo("topics/reports.md");
                    });
        } finally {
            service.close();
        }
    }

    @Test
    void rejectsCandidatesWhoseEvidenceIsAQuestionOrHypothetical() {
        BotMemoryStore memory = new BotMemoryStore(temp.resolve("memory").toString());
        BotService bots = mock(BotService.class);
        when(bots.get("bot-1")).thenReturn(new BotRecord(
                "bot-1", "产品助理", "", "", "🤖", "#e7ebf7",
                "codex", "gpt-6.2-sol", false, false, Map.of(), 1, 1
        ));
        MemoryCaptureService service = new MemoryCaptureService(
                memory,
                bots,
                (model, prompt) -> """
                        [{"text":"The person works at Acme","kind":"fact",
                          "evidence":"如果在 Acme 工作","confidence":0.95}]
                        """,
                true,
                120_000,
                1
        );
        try {
            service.noteTurn("bot-1", "thread-1", "测试", "如果在 Acme 工作会怎样？", "不知道。", "turn-1");
            service.awaitIdle();

            assertThat(memory.get("bot-1").getText()).isEmpty();
            assertThat(memory.get("bot-1").getTopics()).isEmpty();
        } finally {
            service.close();
        }
    }
}
