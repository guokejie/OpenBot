package com.openbot.chat.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.validation.ConstraintViolationException;
import java.nio.file.Path;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.bot.domain.BotRecord;
import com.openbot.bot.service.BotService;
import com.openbot.chat.dto.ChatThreadDto;
import com.openbot.chat.dto.ChatThreadSummaryDto;
import com.openbot.chat.dto.CreateThreadDto;
import com.openbot.chat.repository.AgentTurnRepository;
import com.openbot.chat.repository.ChatRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ChatServiceTest {

    @TempDir
    Path temp;

    @Test
    void loadsTheConversationWithAnEmptyTurnState() {
        String database = temp.resolve("openbot.db").toString();
        BotService bots = mock(BotService.class);
        when(bots.get("bot-1")).thenReturn(new BotRecord(
                "bot-1", "测试 Bot", "帮助测试", "🤖", "#e7ebf7",
                "codex", "gpt-6.2-sol", 1, 1
        ));
        ChatRepository chats = new ChatRepository(database);
        AgentTurnRepository turns = new AgentTurnRepository(database, new ObjectMapper());
        ChatService service = new ChatService(bots, chats, turns);

        ChatThreadSummaryDto summary = service.threads("bot-1", true).getFirst();
        ChatThreadDto thread = service.thread("bot-1", summary.getThread().getId());

        assertThat(thread.getMessages()).isEmpty();
        assertThat(thread.getActiveTurn()).isNull();
        assertThat(thread.getEvents()).isEmpty();
        assertThat(thread.getEventCursor()).isZero();
    }

    @Test
    void createsIndependentConversationsWithAValidatedWorkspace() throws Exception {
        String database = temp.resolve("many-threads.db").toString();
        BotService bots = mock(BotService.class);
        when(bots.get("bot-1")).thenReturn(new BotRecord(
                "bot-1", "测试 Bot", "帮助测试", "🤖", "#e7ebf7",
                "codex", "gpt-6.2-sol", 1, 1
        ));
        ChatRepository chats = new ChatRepository(database);
        AgentTurnRepository turns = new AgentTurnRepository(database, new ObjectMapper());
        ChatService service = new ChatService(bots, chats, turns);
        service.threads("bot-1", true);
        String workspace = temp.resolve("project").toString();
        java.nio.file.Files.createDirectories(Path.of(workspace));

        CreateThreadDto request = new CreateThreadDto();
        request.setTitle("第二个项目");
        request.setWorkspacePath(workspace);
        ChatThreadDto created = service.create("bot-1", request);

        assertThat(service.threads("bot-1", true)).hasSize(2);
        assertThat(created.getThread().getWorkspacePath())
                .isEqualTo(Path.of(workspace).toRealPath().toString());
        assertThat(created.getThread().getTitle()).isEqualTo("第二个项目");
    }

    @Test
    void repositoryValidationRejectsAnOversizedConversationTitle() {
        String database = temp.resolve("thread-validation.db").toString();
        BotService bots = mock(BotService.class);
        when(bots.get("bot-1")).thenReturn(new BotRecord(
                "bot-1", "测试 Bot", "帮助测试", "🤖", "#e7ebf7",
                "codex", "gpt-6.2-sol", 1, 1
        ));
        ChatService service = new ChatService(
                bots,
                new ChatRepository(database),
                new AgentTurnRepository(database, new ObjectMapper())
        );
        CreateThreadDto request = new CreateThreadDto();
        request.setTitle("a".repeat(81));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.create("bot-1", request))
                .isInstanceOf(ConstraintViolationException.class)
                .hasMessage("对话标题不能超过 80 个字符");
    }
}
