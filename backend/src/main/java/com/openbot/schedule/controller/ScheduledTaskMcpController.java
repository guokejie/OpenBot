package com.openbot.schedule.controller;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.openbot.chat.domain.ChatException;
import com.openbot.schedule.service.ScheduledTaskTool;
import com.openbot.schedule.vo.ScheduleRunVo;
import com.openbot.schedule.vo.ScheduledTaskVo;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ScheduledTaskMcpController {

    private final ScheduledTaskTool tool;

    public ScheduledTaskMcpController(ScheduledTaskTool tool) {
        this.tool = tool;
    }

    @PostMapping(
            value = "/api/internal/bot-schedules/mcp/{token}",
            consumes = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<Map<String, Object>> message(
            @PathVariable String token,
            @RequestBody JsonNode request
    ) {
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
                    "serverInfo", Map.of("name", "openbot-automations", "version", "0.1.0")
            );
            case "ping" -> Map.of();
            case "tools/list" -> Map.of("tools", ScheduledTaskTool.DEFINITIONS);
            case "tools/call" -> call(token, params);
            default -> null;
        };
        return result == null
                ? ResponseEntity.ok(Map.of(
                        "jsonrpc", "2.0",
                        "id", id,
                        "error", Map.of("code", -32601, "message", "不支持这个 MCP 方法")
                ))
                : ResponseEntity.ok(Map.of("jsonrpc", "2.0", "id", id, "result", result));
    }

    private Map<String, Object> call(String token, JsonNode params) {
        String name = params.path("name").asText();
        JsonNode arguments = params.path("arguments");
        try {
            if (ScheduledTaskTool.LIST_NAME.equals(name)) {
                String scheduleId = arguments.path("automation_id").asText("");
                if (scheduleId.isBlank()) {
                    return reply(tool.renderList(tool.list(token)), false);
                }
                ScheduledTaskVo task = tool.get(token, scheduleId);
                String text = tool.renderList(List.of(task));
                if (arguments.path("include_runs").asBoolean(false)) {
                    text += "\n\nRecent runs:\n"
                            + tool.renderRuns(tool.runs(token, scheduleId), task.getTimezone());
                }
                return reply(text, false);
            }
            if (!ScheduledTaskTool.MANAGE_NAME.equals(name)) {
                return reply("不支持的自动化工具。", true);
            }

            String action = arguments.path("action").asText("");
            String scheduleId = arguments.path("automation_id").asText("");
            return switch (action) {
                case "create" -> reply(tool.renderCreated(tool.create(token, submission(arguments))), false);
                case "update" -> {
                    ScheduledTaskVo updated = tool.update(token, scheduleId, submission(arguments));
                    yield reply(tool.renderUpdated(updated), false);
                }
                case "enable" -> {
                    ScheduledTaskVo enabled = tool.setEnabled(token, scheduleId, true);
                    yield reply("已启用自动化「" + enabled.getName() + "」。", false);
                }
                case "disable" -> {
                    ScheduledTaskVo disabled = tool.setEnabled(token, scheduleId, false);
                    yield reply("已暂停自动化「" + disabled.getName() + "」。", false);
                }
                case "run_now" -> {
                    ScheduleRunVo run = tool.runNow(token, scheduleId);
                    yield reply("已启动自动化，运行记录 " + run.getId() + "。", false);
                }
                case "delete" -> {
                    tool.delete(token, scheduleId);
                    yield reply("已永久删除自动化 " + scheduleId + "。", false);
                }
                default -> reply("未知的自动化操作。", true);
            };
        } catch (ChatException exception) {
            return reply(exception.getMessage(), true);
        }
    }

    private static ScheduledTaskTool.Submission submission(JsonNode arguments) {
        return new ScheduledTaskTool.Submission(
                text(arguments, "name"),
                text(arguments, "prompt"),
                text(arguments, "kind"),
                text(arguments, "once_at"),
                text(arguments, "time_of_day"),
                arguments.path("weekday").isInt() ? arguments.path("weekday").asInt() : null,
                text(arguments, "cron_expression"),
                text(arguments, "event_type"),
                arguments.path("payload_filter").isObject()
                        ? arguments.path("payload_filter").toString()
                        : text(arguments, "payload_filter"),
                text(arguments, "timezone"),
                text(arguments, "workspace_path"),
                arguments.path("enabled").isBoolean() ? arguments.path("enabled").asBoolean() : null
        );
    }

    private static String text(JsonNode arguments, String field) {
        return arguments.path(field).isTextual() ? arguments.path(field).asText() : null;
    }

    private static Map<String, Object> reply(String text, boolean error) {
        return Map.of("content", List.of(Map.of("type", "text", "text", text)), "isError", error);
    }
}
