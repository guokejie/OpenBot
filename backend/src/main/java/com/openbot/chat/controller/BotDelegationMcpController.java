package com.openbot.chat.controller;

import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.bot.domain.BotException;
import com.openbot.chat.domain.ChatException;
import com.openbot.chat.service.BotDelegationTool;
import com.openbot.chat.service.BotDelegationTool.Brief;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class BotDelegationMcpController {

    private final BotDelegationTool tool;
    private final ObjectMapper json;

    public BotDelegationMcpController(BotDelegationTool tool, ObjectMapper json) {
        this.tool = tool;
        this.json = json;
    }

    @PostMapping(value = "/api/internal/bot-delegation/mcp/{token}", consumes = MediaType.APPLICATION_JSON_VALUE)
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
                    "serverInfo", Map.of("name", "openbot-delegation", "version", "0.1.0")
            );
            case "ping" -> Map.of();
            case "tools/list" -> Map.of("tools", BotDelegationTool.DEFINITIONS);
            case "tools/call" -> call(token, params);
            default -> null;
        };
        return result == null
                ? ResponseEntity.ok(Map.of("jsonrpc", "2.0", "id", id,
                        "error", Map.of("code", -32601, "message", "不支持这个 MCP 方法")))
                : ResponseEntity.ok(Map.of("jsonrpc", "2.0", "id", id, "result", result));
    }

    private Map<String, Object> call(String token, JsonNode params) {
        JsonNode arguments = params.path("arguments");
        try {
            return switch (params.path("name").asText()) {
                case BotDelegationTool.LIST -> reply(json.valueToTree(tool.teammates(token)).toString(), false);
                case BotDelegationTool.DELEGATE -> accepted(tool.delegate(token, List.of(brief(arguments))));
                case BotDelegationTool.BATCH -> {
                    JsonNode jobs = arguments.path("jobs");
                    if (!jobs.isArray() || jobs.size() > 4) {
                        yield reply("请提供 1 至 4 项子任务。", true);
                    }
                    yield accepted(tool.delegate(token, StreamSupport.stream(jobs.spliterator(), false)
                            .map(BotDelegationMcpController::brief).toList()));
                }
                default -> reply("不支持的委派工具。", true);
            };
        } catch (ChatException | BotException exception) {
            return reply(exception.getMessage(), true);
        }
    }

    private Map<String, Object> accepted(List<Map<String, Object>> jobs) {
        return reply(json.valueToTree(Map.of("status", "accepted", "jobs", jobs)).toString(), false);
    }

    private static Brief brief(JsonNode arguments) {
        JsonNode files = arguments.path("files");
        if (!files.isMissingNode() && (!files.isArray() || files.size() > 10)) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "单次委派最多携带 10 个附件");
        }
        return new Brief(arguments.path("bot_id").asText(""), arguments.path("task").asText(""),
                StreamSupport.stream(files.spliterator(), false).map(JsonNode::asText).toList());
    }

    private static Map<String, Object> reply(String text, boolean error) {
        return Map.of("content", List.of(Map.of("type", "text", "text", text)), "isError", error);
    }
}
