package com.openbot.bot.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;

import com.openbot.bot.domain.BotMemory;
import com.openbot.bot.domain.MemoryTopic;
import com.openbot.chat.domain.ChatException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BotMemoryStoreTest {

    @TempDir
    Path temp;

    @Test
    void storesTopicsJournalsAndRevertsThem() {
        BotMemoryStore store = new BotMemoryStore(temp.toString());
        store.append("bot-1", "周报按实收金额统计", "person", "test");
        MemoryTopic topic = store.writeTopic(
                "bot-1",
                "weekly-report",
                "周报",
                "固定包含摘要、指标和风险。\napi_key: secret-value",
                "person",
                null
        );

        BotMemory memory = store.get("bot-1");
        assertThat(memory.getTopics()).extracting(item -> item.getName()).containsExactly("weekly-report");
        assertThat(topic.getText()).contains("固定包含摘要").doesNotContain("secret-value");
        assertThat(BotMemoryStore.forPrompt(memory))
                .contains("周报按实收金额统计")
                .contains("memory_update action topic_read")
                .contains("weekly-report");
        assertThat(store.journal("bot-1")).hasSize(2);

        String first = store.journal("bot-1").getFirst().getId();
        store.revert("bot-1", first);
        assertThat(store.get("bot-1").getText()).isEmpty();
    }

    @Test
    void topicNamesAreValidatedAndConcurrentWritesFailClosed() {
        BotMemoryStore store = new BotMemoryStore(temp.toString());
        MemoryTopic topic = store.writeTopic("bot-1", "project-openbot", "OpenBot", "内容", "person", null);

        assertThatThrownBy(() -> store.topic("bot-1", "../secret"))
                .isInstanceOf(ChatException.class);
        assertThatThrownBy(() -> store.writeTopic(
                "bot-1",
                "project-openbot",
                "OpenBot",
                "新内容",
                "person",
                "stale"
        )).isInstanceOf(ChatException.class);
        assertThat(store.topic("bot-1", topic.getName()).getText()).isEqualTo("内容");
    }
}
