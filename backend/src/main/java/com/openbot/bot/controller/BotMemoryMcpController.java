package com.openbot.bot.controller;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.openbot.bot.domain.MemoryTopic;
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
        if (!BotMemoryTool.NAME.equals(params.path("name").asText())) {
            return reply("不支持的记忆工具。", true);
        }
        JsonNode arguments = params.path("arguments");
        String action = arguments.path("action").asText(
                arguments.path("note").isTextual() ? "remember" : ""
        );
        try {
            return switch (action) {
                case "remember" -> {
                    tool.remember(token, required(arguments, "note"));
                    yield reply("已写入当前 Bot 的长期记忆。", false);
                }
                case "replace" -> {
                    tool.replace(token, required(arguments, "old_text"), required(arguments, "new_text"));
                    yield reply("已修改当前 Bot 的长期记忆。", false);
                }
                case "forget" -> {
                    tool.forget(token, required(arguments, "old_text"));
                    yield reply("已从当前 Bot 的记忆中移除匹配内容。", false);
                }
                case "topic_read" -> {
                    MemoryTopic readTopic = tool.topic(token, required(arguments, "topic"));
                    yield reply("# " + readTopic.getTitle() + "\n\n" + readTopic.getText(), false);
                }
                case "topic_write" -> {
                    MemoryTopic writtenTopic = tool.writeTopic(
                            token,
                            required(arguments, "topic"),
                            arguments.path("title").asText(arguments.path("topic").asText()),
                            required(arguments, "text"),
                            arguments.path("revision").asText(null)
                    );
                    yield reply("已保存记忆主题 " + writtenTopic.getName() + "。", false);
                }
                case "topic_delete" -> {
                    tool.deleteTopic(token, required(arguments, "topic"));
                    yield reply("已删除记忆主题。", false);
                }
                default -> reply("未知的记忆操作。", true);
            };
        } catch (ChatException exception) {
            return reply(exception.getMessage(), true);
        }
    }

    private static String required(JsonNode arguments, String field) {
        if (!arguments.path(field).isTextual() || arguments.path(field).asText().isBlank()) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "缺少参数：" + field);
        }
        return arguments.path(field).asText();
    }

    private static Map<String, Object> reply(String text, boolean error) {
        return Map.of("content", List.of(Map.of("type", "text", "text", text)), "isError", error);
    }
}
