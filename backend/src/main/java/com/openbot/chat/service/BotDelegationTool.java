package com.openbot.chat.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import com.openbot.bot.service.BotService;
import com.openbot.chat.domain.ChatException;
import com.openbot.chat.runtime.McpServerMount;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class BotDelegationTool {

    public static final String LIST = "list_teammates";
    public static final String DELEGATE = "delegate_task";
    public static final String BATCH = "delegate_tasks";
    private static final Map<String, Object> ASSIGNMENT = Map.of(
            "type", "object",
            "properties", Map.of(
                    "bot_id", Map.of("type", "string", "description", "An ID from list_teammates"),
                    "task", Map.of("type", "string", "maxLength", 12000),
                    "files", Map.of("type", "array", "maxItems", 10, "items", Map.of("type", "string"),
                            "description", "Exact filenames from the user's attachments on this turn to share")
            ),
            "required", List.of("bot_id", "task"),
            "additionalProperties", false
    );
    public static final List<Map<String, Object>> DEFINITIONS = List.of(
            Map.of("name", LIST, "description", "List teammates available for delegation and their roles.",
                    "inputSchema", Map.of("type", "object", "additionalProperties", false)),
            Map.of("name", DELEGATE, "description",
                    "Assign one explicit user-requested task in the background. Its result returns automatically.",
                    "inputSchema", ASSIGNMENT),
            Map.of("name", BATCH, "description",
                    "Assign independent tasks to up to four different teammates in one batch. "
                            + "Each runs in its own conversation. Finish this turn after receiving the receipt; "
                            + "OpenBot will resume you once all results are available.",
                    "inputSchema", Map.of("type", "object", "additionalProperties", false,
                            "required", List.of("jobs"), "properties", Map.of("jobs", Map.of(
                                    "type", "array", "minItems", 1, "maxItems", 4, "items", ASSIGNMENT))))
    );

    private final BotService bots;
    private final String port;
    private final Map<String, Grant> grants = new ConcurrentHashMap<>();

    public BotDelegationTool(BotService bots, @Value("${local.server.port:${server.port:8080}}") String port) {
        this.bots = bots;
        this.port = port;
    }

    public McpServerMount open(String botId, BooleanSupplier active,
                               Function<List<Brief>, List<Map<String, Object>>> dispatch) {
        String token = UUID.randomUUID().toString();
        grants.put(token, new Grant(botId, active, dispatch));
        return new McpServerMount("http://127.0.0.1:" + port + "/api/internal/bot-delegation/mcp/" + token, token);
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

    public List<Map<String, String>> teammates(String token) {
        Grant grant = requireGrant(token);
        return bots.list().stream()
                .filter(bot -> !bot.getId().equals(grant.botId))
                .filter(bot -> "codex".equals(bot.getAiProviderId()) && bot.getAiModel() != null)
                .map(bot -> Map.of("id", bot.getId(), "name", bot.getName(), "description", bot.getDescription()))
                .toList();
    }

    public List<Map<String, Object>> delegate(String token, List<Brief> jobs) {
        Grant grant = requireGrant(token);
        if (jobs.isEmpty() || jobs.size() > 4 || jobs.stream().map(Brief::getBotId).distinct().count() != jobs.size()
                || jobs.stream().anyMatch(job -> job.botId.isBlank() || job.botId.equals(grant.botId)
                        || job.task.isBlank() || job.task.length() > 12_000 || job.files.size() > 10)) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST,
                    "请选择 1 至 4 个不同的子 Bot，并为每个 Bot 提供 1 至 12000 字的任务");
        }
        return grant.dispatch.apply(jobs);
    }

    private Grant requireGrant(String token) {
        Grant grant = grants.get(token);
        if (grant == null || !grant.active.getAsBoolean() || !bots.get(grant.botId).isCoordinator()) {
            throw new ChatException(ChatException.Reason.CONFLICT, "只有当前主 Bot 的活动会话可以委派任务");
        }
        return grant;
    }

    @Getter
    @AllArgsConstructor
    public static final class Brief {
        private final String botId;
        private final String task;
        private final List<String> files;
    }

    @AllArgsConstructor
    private static final class Grant {
        private final String botId;
        private final BooleanSupplier active;
        private final Function<List<Brief>, List<Map<String, Object>>> dispatch;
    }
}
