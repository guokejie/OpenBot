package com.openbot.bot.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.ai.service.AiProviderService;
import com.openbot.bot.domain.BotException;
import com.openbot.bot.repository.BotMemoryStore;
import com.openbot.bot.repository.BotRepository;
import com.openbot.chat.domain.ChatException;
import com.openbot.chat.repository.AgentTurnRepository;
import com.openbot.chat.repository.ChatRepository;
import com.openbot.schedule.repository.ScheduledTaskRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BotServiceDeletionTest {

    @TempDir
    Path temp;

    private String database;
    private BotRepository bots;
    private ChatRepository chats;
    private ScheduledTaskRepository schedules;
    private BotMemoryStore memory;
    private BotService service;

    @BeforeEach
    void setUp() {
        database = temp.resolve("openbot.db").toString();
        bots = new BotRepository(database);
        chats = new ChatRepository(database);
        new AgentTurnRepository(database, new ObjectMapper());
        schedules = new ScheduledTaskRepository(database);
        memory = mock(BotMemoryStore.class);
        service = new BotService(database, bots, mock(AiProviderService.class), chats, schedules, memory);
    }

    @Test
    void rollsBackBotAndScheduleDeletionsWhenChatDeletionFails() throws SQLException {
        chats.createThread("frontend", "保留的对话", temp.toString());
        execute("""
                INSERT INTO scheduled_tasks
                    (id, bot_id, name, prompt, kind, timezone, created_at, updated_at)
                VALUES ('task-1', 'frontend', '定时任务', '提示词', 'once', 'UTC', 1, 1)
                """);
        execute("""
                CREATE TRIGGER block_thread_deletion BEFORE DELETE ON bot_threads
                BEGIN
                    SELECT RAISE(ABORT, 'test deletion failure');
                END
                """);

        assertThatThrownBy(() -> service.delete("frontend"))
                .isInstanceOfSatisfying(BotException.class,
                        error -> assertThat(error.getReason()).isEqualTo(BotException.Reason.INTERNAL));
        assertThat(bots.find("frontend")).isPresent();
        assertThat(schedules.find("task-1")).isPresent();
        verifyNoInteractions(memory);

        execute("DROP TRIGGER block_thread_deletion");
        service.delete("frontend");

        assertThat(bots.find("frontend")).isEmpty();
        assertThat(bots.find("backend")).isPresent();
        assertThat(schedules.find("task-1")).isEmpty();
        verify(memory).delete("frontend");
    }

    @Test
    void canRetryMemoryCleanupAfterTheDatabaseCommit() {
        service.delete("backend");
        doThrow(new ChatException(ChatException.Reason.INTERNAL, "记忆清理失败"))
                .doNothing().when(memory).delete("frontend");

        assertThatThrownBy(() -> service.delete("frontend")).isInstanceOf(ChatException.class);
        assertThat(bots.find("frontend")).isEmpty();

        BotRepository reopened = new BotRepository(database);
        assertThat(reopened.findAll()).isEmpty();
        var restarted = new BotService(database, reopened, mock(AiProviderService.class), chats, schedules, memory);
        restarted.delete("frontend");
        verify(memory, times(2)).delete("frontend");

        assertThatThrownBy(() -> restarted.delete("frontend"))
                .isInstanceOfSatisfying(BotException.class,
                        error -> assertThat(error.getReason()).isEqualTo(BotException.Reason.NOT_FOUND));
    }

    private void execute(String sql) throws SQLException {
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + database);
             var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
