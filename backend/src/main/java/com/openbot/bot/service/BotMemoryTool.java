package com.openbot.bot.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

import com.openbot.bot.repository.BotMemoryStore;
import com.openbot.bot.domain.MemoryTopic;
import com.openbot.chat.domain.ChatException;
import com.openbot.chat.runtime.McpServerMount;
import lombok.AllArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class BotMemoryTool {

    public static final String NAME = "memory_update";
    public static final Map<String, Object> DEFINITION = Map.of(
            "name", NAME,
            "description", "Maintain this bot's durable memory. remember appends one fact or preference; replace "
                    + "changes one exact passage; forget removes matching lines from main and topic memory; topic_read "
                    + "loads a longer note; topic_write creates or updates a longer note; topic_delete removes one. "
                    + "Use only verified user-provided facts, never secrets or transient task details.",
            "inputSchema", Map.of(
                    "type", "object",
                    "properties", Map.of(
                            "action", Map.of(
                                    "type", "string",
                                    "enum", List.of("remember", "replace", "forget", "topic_read", "topic_write", "topic_delete")
                            ),
                            "note", Map.of("type", "string", "description", "remember: one concise fact or preference"),
                            "old_text", Map.of("type", "string", "description", "replace or forget: exact existing text"),
                            "new_text", Map.of("type", "string", "description", "replace: replacement text"),
                            "topic", Map.of("type", "string", "description", "Lowercase name with hyphens"),
                            "title", Map.of("type", "string", "description", "topic_write: short title"),
                            "text", Map.of("type", "string", "description", "topic_write: topic contents"),
                            "revision", Map.of("type", "string", "description", "topic_write: optional loaded revision")
                    ),
                    "required", List.of("action"),
                    "additionalProperties", false
            )
    );

    private final BotMemoryStore memory;
    private final String port;
    private final Map<String, Grant> grants = new ConcurrentHashMap<>();

    public BotMemoryTool(BotMemoryStore memory, @Value("${local.server.port:${server.port:8080}}") String port) {
        this.memory = memory;
        this.port = port;
    }

    public McpServerMount open(String botId, BooleanSupplier active) {
        String token = UUID.randomUUID().toString();
        grants.put(token, new Grant(botId, active));
        return new McpServerMount("http://127.0.0.1:" + port + "/api/internal/bot-memory/mcp/" + token, token);
    }

    public void close(McpServerMount mount) {
        if (mount != null) {
            grants.remove(mount.getToken());
        }
    }

    public boolean active(String token) {
        Grant grant = grants.get(token);
        return grant != null && grant.active.getAsBoolean();
    }

    public void remember(String token, String note) {
        memory.remember(grant(token).botId, note);
    }

    public void replace(String token, String oldText, String newText) {
        memory.replaceText(grant(token).botId, oldText, newText);
    }

    public void forget(String token, String text) {
        memory.forget(grant(token).botId, text);
    }

    public MemoryTopic topic(String token, String name) {
        return memory.topic(grant(token).botId, name);
    }

    public MemoryTopic writeTopic(
            String token,
            String name,
            String title,
            String text,
            String revision
    ) {
        return memory.writeTopic(grant(token).botId, name, title, text, "bot", revision);
    }

    public void deleteTopic(String token, String name) {
        memory.deleteTopic(grant(token).botId, name, "bot");
    }

    private Grant grant(String token) {
        Grant grant = grants.get(token);
        if (grant == null || !grant.active.getAsBoolean()) {
            throw new ChatException(ChatException.Reason.CONFLICT, "这个记忆工具会话已结束。");
        }
        return grant;
    }

    @AllArgsConstructor
    private static final class Grant {
        private final String botId;
        private final BooleanSupplier active;
    }
}
