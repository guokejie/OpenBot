package com.openbot.chat.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.Map;

import com.openbot.chat.domain.ChatMessagePreview;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ChatRepositoryTest {

    @TempDir
    Path temp;

    @Test
    void previewsTheLatestMessageAcrossOpenBotConversations() throws Exception {
        Path database = temp.resolve("openbot.db");
        ChatRepository repository = new ChatRepository(database.toString());
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
             Statement statement = connection.createStatement()) {
            statement.execute("""
                    INSERT INTO bot_threads(id, bot_id, title, archived, created_at, updated_at) VALUES
                      ('first', 'bot-1', '第一个会话', 0, 1, 20),
                      ('second', 'bot-1', '第二个会话', 0, 2, 9),
                      ('archived', 'bot-1', '归档会话', 1, 3, 10),
                      ('room', 'bot-1', '群聊会话', 0, 4, 11),
                      ('empty', 'bot-2', '空会话', 0, 5, 5),
                      ('files', 'bot-3', '附件会话', 0, 6, 12)
                    """);
            statement.execute("""
                    INSERT INTO project_room_steps(id, request_id, room_id, position, bot_id, bot_name, avatar, color, thread_id)
                    VALUES ('step', 'request', 'room-1', 0, 'bot-1', 'Bot', '', '', 'room')
                    """);
            statement.execute("""
                    INSERT INTO messages(id, thread_id, role, kind, text, created_at) VALUES
                      ('m1', 'first', 'user', 'text', '较早的消息', 7),
                      ('m2', 'second', 'user', 'text', '提问', 8),
                      ('m3', 'second', 'assistant', 'text', '最新回复', 9),
                      ('m4', 'archived', 'assistant', 'text', '归档消息', 10),
                      ('m5', 'room', 'assistant', 'text', '群聊回复', 11),
                      ('m6', 'files', 'user', 'text', '', 12)
                    """);
            statement.execute("INSERT INTO chat_attachments(id, message_id, name, content) VALUES ('a1', 'm6', '报告.md', X'')");
        }

        Map<String, ChatMessagePreview> previews = repository.latestBotMessages();
        assertThat(previews).containsOnlyKeys("bot-1", "bot-3");
        assertThat(previews.get("bot-1").getText()).isEqualTo("最新回复");
        assertThat(previews.get("bot-1").getCreatedAt()).isEqualTo(9);
        assertThat(previews.get("bot-3").getText()).isEqualTo("[附件] 报告.md");

        repository.updateThread("second", "第二个会话", null, true);
        assertThat(repository.latestBotMessages().get("bot-1").getText()).isEqualTo("较早的消息");
    }

    @Test
    void migratesTheSingleConversationSchemaWithoutLosingHistory() throws Exception {
        Path database = temp.resolve("openbot.db");
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
             Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE bot_threads (
                      id TEXT PRIMARY KEY,
                      bot_id TEXT NOT NULL UNIQUE,
                      title TEXT NOT NULL,
                      native_session_id TEXT,
                      created_at INTEGER NOT NULL,
                      updated_at INTEGER NOT NULL
                    )
                    """);
            statement.execute("""
                    INSERT INTO bot_threads(id, bot_id, title, native_session_id, created_at, updated_at)
                    VALUES ('thread-1', 'bot-1', '旧对话', 'session-1', 1, 2)
                    """);
            statement.execute("""
                    CREATE TABLE messages (
                      id TEXT PRIMARY KEY,
                      thread_id TEXT NOT NULL,
                      role TEXT NOT NULL,
                      kind TEXT NOT NULL,
                      text TEXT NOT NULL,
                      created_at INTEGER NOT NULL
                    )
                    """);
            statement.execute("""
                    INSERT INTO messages(id, thread_id, role, kind, text, created_at)
                    VALUES ('message-1', 'thread-1', 'user', 'text', '保留我', 3)
                    """);
        }

        ChatRepository repository = new ChatRepository(database.toString());
        repository.createThread("bot-1", "第二个对话", null);

        assertThat(repository.threadsForBot("bot-1", true)).hasSize(2);
        assertThat(repository.findThread("bot-1", "thread-1")).isPresent()
                .get()
                .satisfies(thread -> {
                    assertThat(thread.getTitle()).isEqualTo("旧对话");
                    assertThat(thread.getNativeSessionId()).isEqualTo("session-1");
                    assertThat(thread.getWorkspacePath()).isNull();
                });
        assertThat(repository.messages("thread-1")).extracting(message -> message.getText())
                .containsExactly("保留我");
        assertThat(repository.latestBotMessages().get("bot-1").getText()).isEqualTo("保留我");
    }
}
