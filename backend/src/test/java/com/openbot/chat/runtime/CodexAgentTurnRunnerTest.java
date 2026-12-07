package com.openbot.chat.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.ai.service.AiCliRunner;
import com.openbot.bot.domain.BotRecord;
import com.openbot.chat.domain.ChatException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.io.TempDir;

class CodexAgentTurnRunnerTest {

    @TempDir
    Path temp;

    @ParameterizedTest
    @CsvSource({
            "false,true,Prefer a short weekly report.,true,true,false",
            "true,true,Use actual payments in the weekly report.,true,true,false",
            "true,true,'',true,true,false",
            "true,false,'',true,true,false",
            "true,true,Use actual payments in the weekly report.,false,true,false",
            "true,true,'',true,false,false",
            "true,true,Current Bot memory.,true,true,true"
    })
    void sendsCurrentMemoryInsideConfirmedSandboxAndRejectsEscalation(
            boolean resume, boolean memoryEnabled, String expectedNotes, boolean confirmProfile,
            boolean applyMcpOverride, boolean loseSession
    ) throws Exception {
        Path cli = temp.resolve("fake-codex");
        Files.writeString(cli, """
                #!/usr/bin/env python3
                import json
                import sys
                from pathlib import Path

                if sys.argv[1:] == ["mcp", "list", "--json"]:
                    print(json.dumps([{"name": "inherited", "enabled": True, "transport": {"type": "stdio"}},
                                      {"name": "personal-http", "enabled": True, "transport": {"type": "streamable_http"}}]))
                    sys.exit(0)

                def send(message):
                    print(json.dumps(message), flush=True)

                for line in sys.stdin:
                    request = json.loads(line)
                    method = request.get("method")
                    request_id = request.get("id")
                    if method == "initialize":
                        send({"jsonrpc": "2.0", "id": request_id, "result": {"userAgent": "fake-codex"}})
                    elif method == "config/read":
                        override = next(arg for arg in sys.argv if arg.startswith("mcp_servers={"))
                        assert '"inherited"={enabled=false,command="false"}' in override
                        assert '"personal-http"={enabled=false,url="http://127.0.0.1:1"}' in override
                        mounts = {"inherited": {"enabled": Path("mcp-override-ignored").exists()},
                                  "personal-http": {"enabled": False}}
                        for arg in sys.argv:
                            if arg.startswith("mcp_servers.openbot_delegation.url="):
                                mounts["openbot_delegation"] = {"url": json.loads(arg.split("=", 1)[1])}
                        if Path("with-delegation").exists():
                            assert mounts["openbot_delegation"]["url"].endswith("/bot-delegation/mcp/test")
                        else:
                            assert "openbot_delegation" not in mounts
                        send({"jsonrpc": "2.0", "id": request_id, "result": {"config": {"features": {
                            "shell_tool": "features.shell_tool=false" not in sys.argv,
                            "unified_exec": "features.unified_exec=false" not in sys.argv},
                            "mcp_servers": mounts}}})
                    elif method in ("thread/start", "thread/resume"):
                        if method == "thread/resume" and Path("missing-session").exists():
                            send({"jsonrpc": "2.0", "id": request_id,
                                  "error": {"code": -32602, "message": "thread not found"}})
                            continue
                        params = request["params"]
                        Path("thread-request.json").write_text(json.dumps(request))
                        profile = params["permissions"]
                        assert "config" not in params
                        rule = next(arg for arg in sys.argv if arg.startswith("permissions." + profile + "="))
                        assert '="deny"' in rule and 'enabled=false' in rule
                        send({"jsonrpc": "2.0", "id": request_id, "result": {"thread": {"id": "session-1"},
                              "activePermissionProfile": {"id": profile if not Path("wrong-profile").exists() else ":workspace"},
                              "approvalPolicy": params["approvalPolicy"]}})
                    elif method == "turn/start":
                        Path("turn-request.json").write_text(json.dumps(request))
                        send({"jsonrpc": "2.0", "id": request_id, "result": {"turn": {"id": "native-turn-1"}}})
                        send({"jsonrpc": "2.0", "id": 77, "method": "item/commandExecution/requestApproval",
                              "params": {"threadId": "session-1", "turnId": "native-turn-1",
                                         "itemId": "tool-1", "startedAtMs": 1, "command": "pwd"}})
                    elif request_id == 77:
                        assert request["result"]["decision"] == "decline"
                        send({"jsonrpc": "2.0", "method": "item/started",
                              "params": {"threadId": "session-1", "turnId": "native-turn-1", "startedAtMs": 2,
                                         "item": {"id": "tool-1", "type": "commandExecution", "command": "pwd"}}})
                        send({"jsonrpc": "2.0", "method": "item/completed",
                              "params": {"threadId": "session-1", "turnId": "native-turn-1", "completedAtMs": 3,
                                         "item": {"id": "tool-1", "type": "commandExecution", "status": "completed",
                                                  "aggregatedOutput": "/tmp/openbot", "exitCode": 0}}})
                        send({"jsonrpc": "2.0", "method": "item/agentMessage/delta",
                              "params": {"threadId": "session-1", "turnId": "native-turn-1",
                                         "itemId": "message-1", "delta": "你"}})
                        send({"jsonrpc": "2.0", "method": "item/agentMessage/delta",
                              "params": {"threadId": "session-1", "turnId": "native-turn-1",
                                         "itemId": "message-1", "delta": "好"}})
                        send({"jsonrpc": "2.0", "method": "item/completed",
                              "params": {"threadId": "session-1", "turnId": "native-turn-1", "completedAtMs": 4,
                                         "item": {"id": "message-1", "type": "agentMessage", "text": "你好"}}})
                        send({"jsonrpc": "2.0", "method": "thread/tokenUsage/updated",
                              "params": {"threadId": "session-1", "turnId": "native-turn-1",
                                         "tokenUsage": {"total": {"inputTokens": 1200, "outputTokens": 300,
                                                                  "cachedInputTokens": 400}}}})
                        send({"jsonrpc": "2.0", "method": "turn/completed",
                              "params": {"threadId": "session-1", "turn": {"id": "native-turn-1", "status": "completed"}}})
                    elif request_id is not None and method is None:
                        pass
                """, StandardCharsets.UTF_8);
        Files.setPosixFilePermissions(cli, Set.of(
                PosixFilePermission.OWNER_READ,
                PosixFilePermission.OWNER_WRITE,
                PosixFilePermission.OWNER_EXECUTE
        ));

        ObjectMapper json = new ObjectMapper();
        CodexWorkspacePolicy policy = new CodexWorkspacePolicy(
                temp.resolve("workspaces").toString(), temp.resolve("memory").toString(), temp.resolve("app.db").toString()
        );
        CodexAgentTurnRunner runner = new CodexAgentTurnRunner(json, cli.toString(), 10, policy, new AiCliRunner());
        RecordingObserver observer = new RecordingObserver();
        Path workspace = Files.createDirectories(temp.resolve("workspace"));
        if (!confirmProfile) {
            Files.createFile(workspace.resolve("wrong-profile"));
        }
        if (!applyMcpOverride) {
            Files.createFile(workspace.resolve("mcp-override-ignored"));
        }
        if (loseSession) {
            Files.createFile(workspace.resolve("missing-session"));
        }
        if (resume) {
            Files.createFile(workspace.resolve("with-delegation"));
        }
        AgentTurnRunner.AgentTurnHandle handle = runner.start(
                new Request(workspace, "请检查目录", resume ? "session-1" : null, memoryEnabled, expectedNotes),
                observer
        );

        assertThat(observer.completed.await(5, TimeUnit.SECONDS)).isTrue();
        if (!applyMcpOverride) {
            assertThat(observer.failure).contains("未关闭 OpenBot 管理范围之外的 MCP");
            assertThat(workspace.resolve("thread-request.json")).doesNotExist();
            runner.close();
            return;
        }
        if (!confirmProfile) {
            assertThat(observer.failure).contains("未确认 OpenBot 的文件隔离");
            assertThat(workspace.resolve("turn-request.json")).doesNotExist();
            runner.close();
            return;
        }
        assertThat(observer.failure).isNull();
        assertThat(observer.approval.getCount()).isEqualTo(1);
        JsonNode threadRequest = json.readTree(workspace.resolve("thread-request.json").toFile());
        assertThat(threadRequest.path("method").asText()).isEqualTo(resume && !loseSession ? "thread/resume" : "thread/start");
        if (resume && !loseSession) {
            assertThat(threadRequest.path("params").path("threadId").asText()).isEqualTo("session-1");
        }
        String instructions = threadRequest.path("params").path("developerInstructions").asText();
        assertThat(instructions).doesNotContain("OpenBot memory for this turn", "weekly report.");
        if (resume) {
            assertThat(instructions).contains("list_teammates", "delegate_task");
        } else {
            assertThat(instructions).doesNotContain("delegate_task");
        }
        JsonNode turnRequest = json.readTree(workspace.resolve("turn-request.json").toFile());
        assertThat(turnRequest.path("params").path("threadId").asText()).isEqualTo("session-1");
        String input = turnRequest.path("params").path("input").path(0).path("text").asText();
        assertThat(input).contains("replacing all earlier OpenBot memory snapshots").endsWith("User request:\n请检查目录");
        assertThat(observer.sessionRebuilt).isEqualTo(loseSession);
        if (loseSession) {
            assertThat(input).contains("Earlier messages from this OpenBot conversation", "Earlier user task");
        } else if (resume) {
            assertThat(input).doesNotContain("Earlier user task");
        }
        JsonNode snapshot = json.readTree(input.lines().skip(1).findFirst().orElseThrow());
        assertThat(snapshot.path("enabled").asBoolean()).isEqualTo(memoryEnabled);
        assertThat(snapshot.path("notes").asText()).isEqualTo(expectedNotes);
        assertThat(turnRequest.path("params").path("permissions")).isEqualTo(threadRequest.path("params").path("permissions"));
        assertThat(turnRequest.path("params").has("sandboxPolicy")).isFalse();
        assertThatThrownBy(() -> handle.approve("outside", true)).isInstanceOf(ChatException.class);

        assertThat(observer.sessionId).isEqualTo("session-1");
        assertThat(observer.tools).containsExactly("commandExecution:pwd");
        assertThat(observer.deltas).containsExactly("你", "好");
        assertThat(observer.finalText).isEqualTo("你好");
        assertThat(observer.usage)
                .containsEntry("inputTokens", 1200L)
                .containsEntry("outputTokens", 300L)
                .containsEntry("cachedInputTokens", 400L);
        runner.close();
    }

    private static final class Request implements AgentTurnRunner.AgentTurnRequest {

        private final Path workspace;
        private final String prompt;
        private final String sessionId;
        private final boolean memoryEnabled;
        private final String notes;

        private Request(Path workspace, String prompt, String sessionId, boolean memoryEnabled, String notes) {
            this.workspace = workspace;
            this.prompt = prompt;
            this.sessionId = sessionId;
            this.memoryEnabled = memoryEnabled;
            this.notes = notes;
        }

        @Override
        public BotRecord bot() {
            return new BotRecord(
                    "bot-1", "测试 Bot", "检查项目", "🤖", "#e7ebf7",
                    "codex", "gpt-6.2-sol", 1, 1
            );
        }

        @Override
        public String nativeSessionId() {
            return sessionId;
        }

        @Override
        public Path workspace() {
            return workspace;
        }

        @Override
        public String prompt() {
            return prompt;
        }

        @Override
        public McpServerMount memoryTool() {
            return memoryEnabled
                    ? new McpServerMount("http://127.0.0.1:8080/api/internal/bot-memory/mcp/test", "test") : null;
        }

        @Override
        public McpServerMount delegationTool() {
            return sessionId == null ? null : new McpServerMount(
                    "http://127.0.0.1:8080/api/internal/bot-delegation/mcp/test", "test");
        }

        @Override
        public List<Map<String, String>> recoveryHistory() {
            return List.of(Map.of("role", "user", "text", "Earlier user task"));
        }

        @Override
        public String memoryText() {
            return notes;
        }
    }

    private static final class RecordingObserver implements AgentTurnRunner.AgentTurnObserver {

        private final CountDownLatch approval = new CountDownLatch(1);
        private final CountDownLatch completed = new CountDownLatch(1);
        private final List<String> tools = new ArrayList<>();
        private final List<String> deltas = new ArrayList<>();
        private Map<String, Object> usage;
        private volatile String sessionId;
        private boolean sessionRebuilt;

        @Override
        public void sessionRebuilt() {
            sessionRebuilt = true;
        }
        private volatile String finalText;
        private volatile String failure;

        @Override
        public void sessionStarted(String nativeSessionId) {
            sessionId = nativeSessionId;
        }

        @Override
        public void assistantDelta(String delta) {
            deltas.add(delta);
        }

        @Override
        public void assistantCompleted(String text) {
            finalText = text;
        }

        @Override
        public void usageUpdated(Map<String, Object> usage) {
            this.usage = usage;
        }

        @Override
        public void toolStarted(
                String itemId,
                String tool,
                String summary,
                Map<String, Object> input
        ) {
            tools.add("commandExecution:" + tool);
        }

        @Override
        public void toolCompleted(String itemId, boolean ok, Object output) {
        }

        @Override
        public void approvalRequested(
                String requestId,
                String tool,
                String summary,
                Map<String, Object> details
        ) {
            approval.countDown();
        }

        @Override
        public void approvalResolved(String requestId, boolean allow) {
        }

        @Override
        public void completed() {
            completed.countDown();
        }

        @Override
        public void failed(String message) {
            failure = message;
            completed.countDown();
        }
    }
}
