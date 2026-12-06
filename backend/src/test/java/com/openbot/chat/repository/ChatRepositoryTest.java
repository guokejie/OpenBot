package com.openbot.chat.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ChatRepositoryTest {

    @TempDir
    Path temp;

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
    }
}
