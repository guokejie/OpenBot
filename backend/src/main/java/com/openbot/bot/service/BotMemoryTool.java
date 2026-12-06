package com.openbot.bot.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

import com.openbot.bot.repository.BotMemoryStore;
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
            "description", "Save one lasting preference or fact for this bot. Use only when the user explicitly asks "
                    + "to remember it. Do not save secrets, credentials, or transient task details.",
            "inputSchema", Map.of(
                    "type", "object",
                    "properties", Map.of("note", Map.of("type", "string", "description", "One concise note")),
                    "required", List.of("note"),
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
        Grant grant = grants.get(token);
        if (grant == null || !grant.active.getAsBoolean()) {
            throw new ChatException(ChatException.Reason.CONFLICT, "这个记忆工具会话已结束。");
        }
        memory.remember(grant.botId, note);
    }

    @AllArgsConstructor
    private static final class Grant {
        private final String botId;
        private final BooleanSupplier active;
    }
}
