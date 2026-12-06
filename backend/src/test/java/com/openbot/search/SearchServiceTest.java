package com.openbot.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.bot.domain.BotRecord;
import com.openbot.bot.repository.BotMemoryStore;
import com.openbot.bot.repository.BotRepository;
import com.openbot.bot.service.BotService;
import com.openbot.chat.domain.ChatThreadRecord;
import com.openbot.chat.repository.AgentTurnRepository;
import com.openbot.chat.repository.ChatRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SearchServiceTest {

    @TempDir
    Path temp;

    @Test
    void searchesMessagesAndBotMemory() {
        String database = temp.resolve("search.db").toString();
        new BotRepository(database);
        ChatRepository chats = new ChatRepository(database);
        AgentTurnRepository turns = new AgentTurnRepository(database, new ObjectMapper());
        BotService bots = mock(BotService.class);
        BotRecord bot = new BotRecord(
                "bot-1", "产品助理", "整理计划", "🤖", "#e7ebf7",
                "codex", "gpt-6.2-sol", 1, 1
        );
        when(bots.list()).thenReturn(List.of(bot));
        BotMemoryStore memory = new BotMemoryStore(temp.resolve("memory").toString());
        memory.remember("bot-1", "销售周报默认按实收金额统计");
        ChatThreadRecord thread = chats.createThread("bot-1", "Release Plan", null);
        turns.create("turn-1", thread.getId(), null, System.currentTimeMillis(), "检查 release plan", List.of());

        SearchService search = new SearchService(bots, chats, memory);

        assertThat(search.search("release"))
                .extracting(hit -> hit.getType())
                .containsExactly("message");
        assertThat(search.search("实收"))
                .extracting(hit -> hit.getType())
                .containsExactly("memory");
    }
}
