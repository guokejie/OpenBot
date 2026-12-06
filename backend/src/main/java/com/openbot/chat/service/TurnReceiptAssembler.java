package com.openbot.chat.service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.openbot.chat.domain.AgentEventRecord;
import com.openbot.chat.domain.AgentTurnRecord;
import com.openbot.chat.vo.TurnReceiptVo;

public final class TurnReceiptAssembler {

    private TurnReceiptAssembler() {
    }

    public static TurnReceiptVo build(
            AgentTurnRecord turn,
            List<AgentEventRecord> events,
            String workspacePath,
            List<String> externalActivity
    ) {
        String executionWorkspace = turn.getWorkspacePath() == null ? workspacePath : turn.getWorkspacePath();
        Map<String, String> toolNames = new LinkedHashMap<>();
        Map<String, TurnReceiptVo.FileChange> files = new LinkedHashMap<>();
        List<TurnReceiptVo.Artifact> artifacts = new ArrayList<>();
        TurnReceiptVo.Usage usage = null;
        int toolCount = 0;
        int failedToolCount = 0;

        for (AgentEventRecord event : events) {
            Map<String, Object> data = event.getData();
            if ("tool.started".equals(event.getType())) {
                toolCount++;
                String itemId = string(data.get("itemId"));
                if (!itemId.isBlank()) {
                    toolNames.put(itemId, string(data.get("tool")));
                }
            } else if ("tool.completed".equals(event.getType())) {
                if (Boolean.FALSE.equals(data.get("ok"))) {
                    failedToolCount++;
                }
                String itemId = string(data.get("itemId"));
                String tool = toolNames.getOrDefault(itemId, "");
                for (TurnReceiptVo.FileChange file : fileChanges(data.get("output"), tool, executionWorkspace)) {
                    files.put(file.getPath(), file);
                }
            } else if ("turn.usage".equals(event.getType())) {
                usage = usage(data);
            } else if ("turn.completed".equals(event.getType())) {
                Object delivered = data.get("files");
                if (delivered instanceof List<?> list) {
                    for (Object item : list) {
                        if (item instanceof Map<?, ?> file) {
                            String name = string(file.get("name"));
                            if (!name.isBlank()) {
                                artifacts.add(new TurnReceiptVo.Artifact(name, number(file.get("size"))));
                            }
                        }
                    }
                }
            }
        }

        long updatedAt = turn.getUpdatedAt();
        return new TurnReceiptVo(
                turn.getId(),
                turn.getStatus(),
                turn.getPromptText(),
                turn.getError(),
                failureKind(turn),
                turn.getRetryOf(),
                turn.getWorkspacePath(),
                externalActivity,
                turn.getCreatedAt(),
                updatedAt,
                Math.max(0, updatedAt - turn.getCreatedAt()),
                toolCount,
                failedToolCount,
                List.copyOf(files.values()),
                List.copyOf(artifacts),
                usage
        );
    }

    private static List<TurnReceiptVo.FileChange> fileChanges(
            Object output,
            String tool,
            String workspacePath
    ) {
        if (!(output instanceof List<?> changes)) {
            return List.of();
        }
        List<TurnReceiptVo.FileChange> files = new ArrayList<>();
        for (Object value : changes) {
            if (!(value instanceof Map<?, ?> change)) {
                continue;
            }
            String path = shortPath(string(change.get("path")), workspacePath);
            String diff = string(change.get("diff"));
            if (path.isBlank() && diff.isBlank()) {
                continue;
            }
            if (path.isBlank()) {
                path = tool.isBlank() ? "未命名文件" : tool;
            }
            files.add(new TurnReceiptVo.FileChange(
                    path,
                    changeKind(change.get("kind")),
                    diff,
                    lineCount(diff, '+'),
                    lineCount(diff, '-')
            ));
        }
        return files;
    }

    private static TurnReceiptVo.Usage usage(Map<String, Object> data) {
        return new TurnReceiptVo.Usage(
                number(first(data, "inputTokens", "input")),
                number(first(data, "outputTokens", "output")),
                number(first(data, "cachedInputTokens", "cachedInput", "cacheRead")),
                true
        );
    }

    private static String failureKind(AgentTurnRecord turn) {
        if (!"failed".equals(turn.getStatus())) {
            return null;
        }
        if (AgentTurnRecord.INTERRUPTION_MESSAGE.equals(turn.getError())) {
            return "interrupted";
        }
        String error = turn.getError() == null ? "" : turn.getError().toLowerCase(Locale.ROOT);
        if (containsAny(error, "登录", "认证", "401", "403", "unauthorized", "sign in", "auth")) {
            return "authentication";
        }
        if (containsAny(error, "额度", "限额", "quota", "rate limit", "429", "credit")) {
            return "quota";
        }
        if (containsAny(error, "超时", "timeout", "timed out")) {
            return "timeout";
        }
        if (containsAny(error, "进程", "退出", "exited", "process")) {
            return "process";
        }
        if (containsAny(error, "工具", "tool", "命令")) {
            return "tool";
        }
        return "unknown";
    }

    private static String changeKind(Object value) {
        if (value instanceof Map<?, ?> kind) {
            String type = string(kind.get("type"));
            if (!type.isBlank()) {
                return type;
            }
        }
        String text = string(value);
        return text.isBlank() ? "modified" : text;
    }

    private static String shortPath(String path, String workspacePath) {
        if (path == null || path.isBlank() || workspacePath == null || workspacePath.isBlank()) {
            return path == null ? "" : path;
        }
        try {
            Path workspace = Path.of(workspacePath).toAbsolutePath().normalize();
            Path changed = Path.of(path).toAbsolutePath().normalize();
            if (changed.startsWith(workspace)) {
                return workspace.relativize(changed).toString();
            }
        } catch (RuntimeException ignored) {
            // A runtime can report a virtual or platform-specific path; display it unchanged.
        }
        return path;
    }

    private static int lineCount(String diff, char prefix) {
        int count = 0;
        for (String line : diff.lines().toList()) {
            if (!line.isEmpty() && line.charAt(0) == prefix
                    && !(prefix == '+' && line.startsWith("+++"))
                    && !(prefix == '-' && line.startsWith("---"))) {
                count++;
            }
        }
        return count;
    }

    private static Object first(Map<String, Object> data, String... keys) {
        for (String key : keys) {
            if (data.containsKey(key)) {
                return data.get(key);
            }
        }
        return null;
    }

    private static String string(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static long number(Object value) {
        if (value instanceof Number number) {
            return Math.max(0, number.longValue());
        }
        try {
            return Math.max(0, Long.parseLong(string(value)));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static boolean containsAny(String value, String... candidates) {
        for (String candidate : candidates) {
            if (value.contains(candidate)) {
                return true;
            }
        }
        return false;
    }
}
