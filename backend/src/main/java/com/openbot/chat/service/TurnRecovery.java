package com.openbot.chat.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.openbot.chat.domain.AgentEventRecord;
import com.openbot.chat.domain.AgentTurnRecord;
import com.openbot.connect.tool.ConnectedAppTool;
import com.openbot.connect.tool.ConnectedAppTools;

final class TurnRecovery {

    private TurnRecovery() {
    }

    static String requestId(AgentTurnRecord turn) {
        return turn.getUserMessageId() == null ? turn.getId() : turn.getUserMessageId();
    }

    static List<String> externalActivity(List<AgentEventRecord> events) {
        Map<String, String> possible = new LinkedHashMap<>();
        Map<String, String> completed = new LinkedHashMap<>();
        for (AgentEventRecord event : events) {
            Map<String, Object> data = event.getData();
            String itemId = event.getTurnId() + ":" + data.get("itemId");
            if ("delegation.started".equals(event.getType())) {
                possible.put("delegation:" + event.getId(), "向 " + data.get("botName") + " 委派任务");
            } else if ("tool.started".equals(event.getType()) && data.get("input") instanceof Map<?, ?> input) {
                if (input.containsKey("command") || input.containsKey("cwd")) {
                    possible.put(itemId, "终端命令，需检查是否产生外部改动");
                } else if ("openbot_connected_apps".equals(input.get("server"))) {
                    String name = String.valueOf(input.get("tool"));
                    ConnectedAppTool tool = ConnectedAppTools.find(name);
                    if (tool != null && !tool.isReadOnly()) {
                        possible.put(itemId, name);
                    }
                }
            } else if ("tool.completed".equals(event.getType()) && Boolean.TRUE.equals(data.get("ok"))) {
                String label = possible.get(itemId);
                if (label != null && !label.startsWith("终端命令")) {
                    completed.put(itemId, label);
                }
            }
        }
        return possible.entrySet().stream()
                .map(entry -> completed.containsKey(entry.getKey())
                        ? entry.getValue() + "（工具已报告完成）"
                        : entry.getValue() + "（可能已执行）")
                .distinct()
                .toList();
    }
}
