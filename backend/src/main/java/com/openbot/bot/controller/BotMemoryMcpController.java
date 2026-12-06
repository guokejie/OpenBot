package com.openbot.bot.controller;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.openbot.bot.service.BotMemoryTool;
import com.openbot.chat.domain.ChatException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class BotMemoryMcpController {

    private final BotMemoryTool tool;

    public BotMemoryMcpController(BotMemoryTool tool) {
        this.tool = tool;
    }

    @PostMapping(value = "/api/internal/bot-memory/mcp/{token}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> message(@PathVariable String token, @RequestBody JsonNode request) {
        if (!tool.active(token)) {
            return ResponseEntity.notFound().build();
        }

        JsonNode id = request.get("id");
        if (id == null) {
            return ResponseEntity.accepted().build();
        }
        JsonNode params = request.path("params");
        Object result = switch (request.path("method").asText()) {
            case "initialize" -> Map.of(
                    "protocolVersion", params.path("protocolVersion").asText("2025-06-18"),
                    "capabilities", Map.of("tools", Map.of("listChanged", false)),
                    "serverInfo", Map.of("name", "openbot-memory", "version", "0.1.0")
            );
            case "ping" -> Map.of();
            case "tools/list" -> Map.of("tools", List.of(BotMemoryTool.DEFINITION));
            case "tools/call" -> call(token, params);
            default -> null;
        };
        return result == null
                ? ResponseEntity.ok(Map.of("jsonrpc", "2.0", "id", id, "error",
                        Map.of("code", -32601, "message", "不支持这个 MCP 方法")))
                : ResponseEntity.ok(Map.of("jsonrpc", "2.0", "id", id, "result", result));
    }

    private Map<String, Object> call(String token, JsonNode params) {
        if (!BotMemoryTool.NAME.equals(params.path("name").asText())
                || !params.path("arguments").path("note").isTextual()) {
            return reply("请提供要记住的文字。", true);
        }
        try {
            tool.remember(token, params.path("arguments").path("note").asText());
            return reply("已写入当前 Bot 的长期记忆。", false);
        } catch (ChatException exception) {
            return reply(exception.getMessage(), true);
        }
    }

    private static Map<String, Object> reply(String text, boolean error) {
        return Map.of("content", List.of(Map.of("type", "text", "text", text)), "isError", error);
    }
}
