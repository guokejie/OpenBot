package com.openbot.chat.runtime;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import com.openbot.bot.domain.BotRecord;
import com.openbot.chat.domain.AgentQuestion;
import com.openbot.chat.domain.ChatException;

public interface AgentTurnRunner {

    AgentTurnHandle start(AgentTurnRequest request, AgentTurnObserver observer);

    interface AgentTurnRequest {

        BotRecord bot();

        default String modelId() {
            return bot().getAiModel();
        }

        String nativeSessionId();

        Path workspace();

        String prompt();

        default McpServerMount connectedApps() {
            return null;
        }

        default McpServerMount memoryTool() {
            return null;
        }

        default McpServerMount skillsTool() {
            return null;
        }

        default McpServerMount schedulesTool() {
            return null;
        }

        default McpServerMount delegationTool() {
            return null;
        }

        default String memoryText() {
            return "";
        }

        default String skillsText() {
            return "";
        }

        default List<Map<String, String>> recoveryHistory() {
            return List.of();
        }

        default boolean unattended() {
            return false;
        }
    }

    interface AgentTurnHandle {

        void approve(String requestId, boolean allow);

        default void answerQuestion(String requestId, Map<String, String> answers) {
            throw new ChatException(ChatException.Reason.CONFLICT, "这条追问已失效");
        }

        void cancel();
    }

    interface AgentTurnObserver {

        void sessionStarted(String nativeSessionId);

        default void sessionRebuilt() {
        }

        void assistantDelta(String delta);

        void assistantCompleted(String text);

        void toolStarted(String itemId, String tool, String summary, Map<String, Object> input);

        void toolCompleted(String itemId, boolean ok, Object output);

        default void usageUpdated(Map<String, Object> usage) {
        }

        void approvalRequested(
                String requestId,
                String tool,
                String summary,
                Map<String, Object> details
        );

        void approvalResolved(String requestId, boolean allow);

        default void questionRequested(String requestId, List<AgentQuestion> questions) {
        }

        default void questionResolved(String requestId, Map<String, String> answers) {
        }

        void completed();

        void failed(String message);
    }
}
