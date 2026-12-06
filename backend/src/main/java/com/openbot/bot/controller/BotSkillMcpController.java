package com.openbot.bot.controller;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.openbot.bot.domain.BotSkill;
import com.openbot.bot.service.BotSkillTool;
import com.openbot.chat.domain.ChatException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class BotSkillMcpController {

    private final BotSkillTool tool;

    public BotSkillMcpController(BotSkillTool tool) {
        this.tool = tool;
    }

    @PostMapping(value = "/api/internal/bot-skills/mcp/{token}", consumes = MediaType.APPLICATION_JSON_VALUE)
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
                    "serverInfo", Map.of("name", "openbot-skills", "version", "0.1.0")
            );
            case "ping" -> Map.of();
            case "tools/list" -> Map.of("tools", BotSkillTool.DEFINITIONS);
            case "tools/call" -> call(token, params);
            default -> null;
        };
        return result == null
                ? ResponseEntity.ok(Map.of("jsonrpc", "2.0", "id", id, "error",
                        Map.of("code", -32601, "message", "不支持这个 MCP 方法")))
                : ResponseEntity.ok(Map.of("jsonrpc", "2.0", "id", id, "result", result));
    }

    private Map<String, Object> call(String token, JsonNode params) {
        String name = params.path("name").asText();
        JsonNode arguments = params.path("arguments");
        try {
            if (BotSkillTool.LIST_NAME.equals(name)) {
                return reply(tool.renderList(tool.list(token, arguments.path("query").asText(""))), false);
            }
            if (!BotSkillTool.MANAGE_NAME.equals(name)) {
                return reply("不支持的 Skill 工具。", true);
            }
            String action = arguments.path("action").asText();
            String skillName = arguments.path("skill_name").asText("");
            return switch (action) {
                case "read" -> reply(tool.read(token, skillName), false);
                case "create" -> {
                    BotSkill skill = tool.create(token, arguments.path("skill_md").asText());
                    yield reply("已创建 Skill " + skill.getName() + "，等待你在 Bot 设置中审阅并启用。", false);
                }
                case "update" -> {
                    BotSkill skill = tool.update(
                            token,
                            arguments.path("skill_md").asText(),
                            arguments.path("revision").asText(null)
                    );
                    yield reply("已更新 Skill " + skill.getName() + "。", false);
                }
                case "enable" -> reply("已启用 Skill " + tool.setEnabled(token, skillName, true).getName() + "。", false);
                case "disable" -> reply("已停用 Skill " + tool.setEnabled(token, skillName, false).getName() + "。", false);
                case "delete" -> {
                    tool.delete(token, skillName);
                    yield reply("已删除 Skill " + skillName + "。", false);
                }
                default -> reply("未知的 Skill 操作。", true);
            };
        } catch (ChatException exception) {
            return reply(exception.getMessage(), true);
        }
    }

    private static Map<String, Object> reply(String text, boolean error) {
        return Map.of("content", List.of(Map.of("type", "text", "text", text)), "isError", error);
    }
}
