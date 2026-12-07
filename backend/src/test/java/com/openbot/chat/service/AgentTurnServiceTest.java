package com.openbot.chat.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.HashMap;
import java.util.function.Function;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.ai.dto.AiModelDto;
import com.openbot.ai.dto.AiProviderDto;
import com.openbot.ai.dto.AiProviderListDto;
import com.openbot.ai.service.AiCliRunner;
import com.openbot.ai.service.AiProviderService;
import com.openbot.bot.controller.BotMemoryController;
import com.openbot.bot.controller.BotMemoryMcpController;
import com.openbot.bot.domain.BotRecord;
import com.openbot.bot.repository.BotMemoryStore;
import com.openbot.bot.repository.BotRepository;
import com.openbot.bot.repository.BotSkillStore;
import com.openbot.bot.service.BotMemoryTool;
import com.openbot.bot.service.BotSkillTool;
import com.openbot.bot.memory.MemoryCaptureService;
import com.openbot.bot.service.BotService;
import com.openbot.chat.controller.BotDelegationMcpController;
import com.openbot.chat.controller.ChatController;
import com.openbot.chat.controller.ConversationController;
import com.openbot.chat.domain.AgentEventRecord;
import com.openbot.chat.domain.AgentTurnRecord;
import com.openbot.chat.domain.ChatMessageRecord;
import com.openbot.chat.dto.ChatThreadDto;
import com.openbot.chat.repository.AgentTurnRepository;
import com.openbot.chat.repository.ChatRepository;
import com.openbot.chat.repository.DelegationRepository;
import com.openbot.chat.runtime.AgentTurnRunner;
import com.openbot.chat.runtime.CodexAgentTurnRunner;
import com.openbot.chat.runtime.CodexWorkspacePolicy;
import com.openbot.chat.runtime.McpServerMount;
import com.openbot.common.http.ApiValidationExceptionHandler;
import com.openbot.connect.runtime.ConnectedAppsRuntimeService;
import com.openbot.schedule.service.ScheduledTaskTool;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class AgentTurnServiceTest {

    @TempDir
    Path temp;

    @Test
    void persistsAStreamedTurnAndItsVisibleActivity() {
        String database = temp.resolve("openbot.db").toString();
        BotService bots = mock(BotService.class);
        AiProviderService providers = mock(AiProviderService.class);
        when(bots.get("bot-1")).thenReturn(new BotRecord(
                "bot-1", "测试 Bot", "帮助测试", "🤖", "#e7ebf7",
                "codex", "gpt-6.2-sol", 1, 1
        ));
        when(providers.describe(false)).thenReturn(providerList());
        ChatRepository chats = new ChatRepository(database);
        AgentTurnRepository turns = new AgentTurnRepository(database, new ObjectMapper());
        ImmediateRunner runner = new ImmediateRunner();
        MemoryCaptureService capture = mock(MemoryCaptureService.class);
        BotSkillStore skills = new BotSkillStore(temp.resolve("skills").toString());
        ScheduledTaskTool scheduleTool = mock(ScheduledTaskTool.class);
        McpServerMount scheduleMount = new McpServerMount(
                "http://127.0.0.1:8080/api/internal/bot-schedules/mcp/test",
                "test"
        );
        when(scheduleTool.open(
                org.mockito.ArgumentMatchers.eq("bot-1"),
                org.mockito.ArgumentMatchers.any()
        )).thenReturn(scheduleMount);
        skills.save(
                "bot-1",
                "weekly-report",
                "---\nname: weekly-report\ndescription: 生成周报\n---\n\n# 步骤\n\n按实收金额汇总。\n",
                true,
                null,
                "test"
        );
        AgentTurnService service = new AgentTurnService(
                bots,
                providers,
                chats,
                turns,
                new AgentEventBroker(),
                runner,
                mock(ConnectedAppsRuntimeService.class),
                new BotMemoryStore(temp.resolve("memory").toString()),
                skills,
                mock(BotMemoryTool.class),
                new BotSkillTool(new BotSkillStore(temp.resolve("skills").toString()), "8080"),
                scheduleTool,
                new BotDelegationTool(bots, "8080"), new DelegationRepository(database, new ObjectMapper()),
                capture,
                temp.resolve("workspaces").toString()
        );

        ChatService conversations = new ChatService(bots, chats, turns);
        String threadId = conversations.threads("bot-1", true).getFirst().getThread().getId();
        AgentTurnRecord started = service.start("bot-1", threadId, "检查项目");
        assertThat(runner.request.skillsText())
                .contains("weekly-report")
                .contains("按实收金额汇总");
        assertThat(runner.request.skillsTool()).isNotNull();
        assertThat(runner.request.schedulesTool()).isEqualTo(scheduleMount);
        assertThat(runner.request.unattended()).isFalse();
        assertThat(started.getError()).describedAs("turn failure").isNull();
        assertThat(started.getStatus()).isEqualTo("running");
        runner.observer.sessionStarted("codex-session");
        runner.observer.toolStarted("tool-1", "读取文件", "src/App.tsx", java.util.Map.of());
        runner.observer.toolCompleted("tool-1", true, java.util.Map.of("ok", true));
        runner.observer.assistantDelta("项目");
        runner.observer.assistantDelta("正常");
        runner.observer.assistantCompleted("项目正常");
        runner.observer.completed();
        verify(capture).noteTurn(
                "bot-1",
                threadId,
                "与 测试 Bot 的对话",
                "检查项目",
                "项目正常",
                started.getId()
        );

        ChatThreadDto thread = conversations.thread("bot-1", threadId);
        assertThat(thread.getThread().getNativeSessionId()).isEqualTo("codex-session");
        assertThat(thread.getMessages()).extracting(message -> message.getText())
                .containsExactly("检查项目", "项目正常");
        assertThat(thread.getActiveTurn()).isNull();
        assertThat(thread.getEvents()).extracting(event -> event.getType())
                .contains("tool.started", "tool.completed", "turn.completed");
    }

    @Test
    void ignoresEventsThatArriveAfterCancel() {
        String database = temp.resolve("cancelled.db").toString();
        BotService bots = mock(BotService.class);
        AiProviderService providers = mock(AiProviderService.class);
        when(bots.get("bot-1")).thenReturn(new BotRecord(
                "bot-1", "测试 Bot", "帮助测试", "🤖", "#e7ebf7",
                "codex", "gpt-6.2-sol", 1, 1
        ));
        when(providers.describe(false)).thenReturn(providerList());
        ChatRepository chats = new ChatRepository(database);
        AgentTurnRepository turns = new AgentTurnRepository(database, new ObjectMapper());
        CancellingRunner runner = new CancellingRunner();
        AgentTurnService service = new AgentTurnService(
                bots,
                providers,
                chats,
                turns,
                new AgentEventBroker(),
                runner,
                mock(ConnectedAppsRuntimeService.class),
                new BotMemoryStore(temp.resolve("memory").toString()),
                new BotSkillStore(temp.resolve("skills").toString()),
                mock(BotMemoryTool.class),
                new BotSkillTool(new BotSkillStore(temp.resolve("skills").toString()), "8080"),
                mock(ScheduledTaskTool.class), new BotDelegationTool(bots, "8080"), new DelegationRepository(database, new ObjectMapper()),
                mock(MemoryCaptureService.class),
                temp.resolve("cancel-workspaces").toString()
        );

        ChatService conversations = new ChatService(bots, chats, turns);
        String threadId = conversations.threads("bot-1", true).getFirst().getThread().getId();
        AgentTurnRecord started = service.start("bot-1", threadId, "停止这个任务");
        AgentTurnRecord cancelled = service.cancel("bot-1", threadId, started.getId());

        assertThat(cancelled.getStatus()).isEqualTo("cancelled");
        assertThat(cancelled.getAnswerText()).isEmpty();
        assertThat(conversations.thread("bot-1", threadId).getMessages())
                .extracting(message -> message.getText())
                .containsExactly("停止这个任务");
    }

    @Test
    void exposesAReceiptAndRetriesAFailedTurnWithoutDuplicatingTheUserMessage() {
        String database = temp.resolve("receipts.db").toString();
        BotService bots = mock(BotService.class);
        AiProviderService providers = mock(AiProviderService.class);
        when(bots.get("bot-1")).thenReturn(new BotRecord(
                "bot-1", "测试 Bot", "帮助测试", "🤖", "#e7ebf7",
                "codex", "gpt-6.2-sol", 1, 1
        ));
        when(providers.describe(false)).thenReturn(providerList());
        ChatRepository chats = new ChatRepository(database);
        AgentTurnRepository turns = new AgentTurnRepository(database, new ObjectMapper());
        ImmediateRunner runner = new ImmediateRunner();
        AgentTurnService service = new AgentTurnService(
                bots, providers, chats, turns, new AgentEventBroker(), runner,
                mock(ConnectedAppsRuntimeService.class),
                new BotMemoryStore(temp.resolve("memory").toString()),
                new BotSkillStore(temp.resolve("skills").toString()),
                mock(BotMemoryTool.class),
                new BotSkillTool(new BotSkillStore(temp.resolve("skills").toString()), "8080"),
                mock(ScheduledTaskTool.class), new BotDelegationTool(bots, "8080"), new DelegationRepository(database, new ObjectMapper()),
                mock(MemoryCaptureService.class),
                temp.resolve("workspaces").toString()
        );
        ChatService conversations = new ChatService(bots, chats, turns);
        String threadId = chats.createThread("bot-1", "Receipt", temp.toString()).getId();

        AgentTurnRecord first = service.start("bot-1", threadId, "检查并修改项目");
        runner.observer.usageUpdated(Map.of(
                "inputTokens", 1200,
                "outputTokens", 300,
                "cachedInputTokens", 400
        ));
        runner.observer.toolStarted("file-1", "修改文件", "应用代码变更", Map.of());
        runner.observer.toolCompleted("file-1", true, List.of(Map.of(
                "path", temp.resolve("src/App.tsx").toString(),
                "kind", Map.of("type", "update"),
                "diff", "@@ -1 +1 @@\n-old\n+new"
        )));
        runner.observer.assistantCompleted("完成");
        runner.observer.completed();

        ChatThreadDto completedThread = conversations.thread("bot-1", threadId);
        assertThat(completedThread.getReceipts()).hasSize(1);
        assertThat(completedThread.getReceipts().getFirst())
                .satisfies(receipt -> {
                    assertThat(receipt.getPrompt()).isEqualTo("检查并修改项目");
                    assertThat(receipt.getToolCount()).isEqualTo(1);
                    assertThat(receipt.getFiles()).hasSize(1);
                    assertThat(receipt.getFiles().getFirst().getPath()).isEqualTo("src/App.tsx");
                    assertThat(receipt.getUsage().getInputTokens()).isEqualTo(1200);
                });

        AgentTurnRecord second = service.start("bot-1", threadId, "会失败的回合");
        runner.observer.failed("请重新登录：401 Unauthorized");
        ChatThreadDto failedThread = conversations.thread("bot-1", threadId);
        assertThat(failedThread.getReceipts().getLast().getFailureKind()).isEqualTo("authentication");
        assertThat(failedThread.getMessages()).extracting(message -> message.getText())
                .containsExactly("检查并修改项目", "完成", "会失败的回合");

        AgentTurnRecord retried = service.retry("bot-1", threadId, second.getId());
        assertThat(retried.getStatus()).isEqualTo("running");
        assertThat(retried.getPromptText()).isEqualTo("会失败的回合");
        assertThat(retried.getRetryOf()).isEqualTo(second.getId());
        assertThat(conversations.thread("bot-1", threadId).getMessages()).hasSize(3);
        assertThat(service.diagnostics("bot-1", threadId, first.getId()).getEvents())
                .extracting(event -> event.getType())
                .contains("tool.started", "turn.usage", "turn.completed");
    }

    @Test
    void restoresTheExactAttachmentAndWorkspaceAfterRestart() throws Exception {
        String database = temp.resolve("retry-attachment.db").toString();
        BotService bots = mock(BotService.class);
        AiProviderService providers = mock(AiProviderService.class);
        when(bots.get("bot-1")).thenReturn(new BotRecord(
                "bot-1", "测试 Bot", "帮助测试", "🤖", "#e7ebf7",
                "codex", "gpt-6.2-sol", 1, 1
        ));
        when(providers.describe(false)).thenReturn(providerList());
        ChatRepository chats = new ChatRepository(database);
        AgentTurnRepository turns = new AgentTurnRepository(database, new ObjectMapper());
        ImmediateRunner runner = new ImmediateRunner();
        String workspaceRoot = temp.resolve("retry-workspaces").toString();
        BotMemoryStore memory = new BotMemoryStore(temp.resolve("retry-memory").toString());
        BotSkillStore skills = new BotSkillStore(temp.resolve("retry-skills").toString());
        AgentTurnService service = new AgentTurnService(
                bots, providers, chats, turns, new AgentEventBroker(), runner,
                mock(ConnectedAppsRuntimeService.class), memory, skills, mock(BotMemoryTool.class),
                new BotSkillTool(skills, "8080"), mock(ScheduledTaskTool.class), new BotDelegationTool(bots, "8080"), new DelegationRepository(database, new ObjectMapper()),
                mock(MemoryCaptureService.class), workspaceRoot
        );
        Path originalWorkspace = temp.resolve("original");
        Path movedWorkspace = temp.resolve("moved");
        String threadId = chats.createThread("bot-1", "Retry attachment", originalWorkspace.toString()).getId();

        AgentTurnRecord first = service.start("bot-1", threadId, "原始要求");
        runner.observer.assistantCompleted("原始回答");
        runner.observer.completed();

        AgentTurnRecord interrupted = service.start("bot-1", threadId, "处理附件", List.of(new MockMultipartFile(
                "files", "sales.csv", "text/csv", "amount\n10\n".getBytes(StandardCharsets.UTF_8)
        )));
        runner.observer.sessionStarted("original-codex-thread");
        runner.observer.assistantDelta("上一轮已生成一部分内容");
        runner.observer.toolStarted("send-1", "openbot_connected_apps · gmail_send_email", "", Map.of(
                "server", "openbot_connected_apps", "tool", "gmail_send_email"
        ));
        runner.observer.toolCompleted("send-1", true, Map.of());
        String previousOutput = turns.find(interrupted.getId()).orElseThrow().getOutputPath();
        Files.writeString(originalWorkspace.resolve(previousOutput).resolve("partial.md"), "已有的草稿");

        AgentTurnRepository reopened = new AgentTurnRepository(database, new ObjectMapper());
        AgentTurnService resumed = new AgentTurnService(
                bots, providers, chats, reopened, new AgentEventBroker(), runner,
                mock(ConnectedAppsRuntimeService.class), memory, skills, mock(BotMemoryTool.class),
                new BotSkillTool(skills, "8080"), mock(ScheduledTaskTool.class), new BotDelegationTool(bots, "8080"), new DelegationRepository(database, new ObjectMapper()),
                mock(MemoryCaptureService.class), workspaceRoot
        );
        ChatService conversations = new ChatService(bots, chats, reopened);
        assertThat(conversations.thread("bot-1", threadId).getReceipts().getLast())
                .satisfies(receipt -> {
                    assertThat(receipt.getFailureKind()).isEqualTo("interrupted");
                    assertThat(receipt.getExternalActivity()).containsExactly("gmail_send_email（工具已报告完成）");
                });

        chats.updateThread(threadId, "Retry attachment", movedWorkspace.toString(), false);
        AgentTurnRecord later = resumed.start("bot-1", threadId, "处理附件", List.of(new MockMultipartFile(
                "files", "sales.csv", "text/csv", "amount\n20\n".getBytes(StandardCharsets.UTF_8)
        )));
        assertThat(later.getUserMessageId()).isNotEqualTo(interrupted.getUserMessageId());
        assertThat(runner.request.nativeSessionId()).isNull();
        runner.observer.sessionStarted("moved-codex-thread");
        runner.observer.assistantCompleted("另一份附件已处理");
        runner.observer.completed();

        MockMvc http = MockMvcBuilders.standaloneSetup(
                new ChatController(conversations, resumed, reopened, new AgentEventBroker())
        ).setControllerAdvice(new ApiValidationExceptionHandler()).build();
        String retryUrl = "/api/bots/bot-1/threads/" + threadId + "/turns/" + interrupted.getId() + "/retry";
        http.perform(post(retryUrl)).andExpect(status().isConflict());
        http.perform(post(retryUrl).param("acknowledgeActivity", "true")).andExpect(status().isAccepted());

        AgentTurnRecord retried = reopened.active(threadId).orElseThrow();
        assertThat(retried.getRetryOf()).isEqualTo(interrupted.getId());
        assertThat(retried.getUserMessageId()).isEqualTo(interrupted.getUserMessageId());
        assertThat(retried.getWorkspacePath()).isEqualTo(originalWorkspace.toString());
        assertThat(runner.request.workspace()).isEqualTo(originalWorkspace);
        assertThat(runner.request.nativeSessionId()).isNull();
        assertThat(runner.request.recoveryHistory()).containsExactly(
                Map.of("role", "user", "text", "原始要求"),
                Map.of("role", "assistant", "text", "原始回答")
        );
        assertThat(runner.request.prompt())
                .contains("处理附件", "<attached-file", "sales.csv", previousOutput,
                        "上一轮已生成一部分内容", "gmail_send_email")
                .doesNotContain("另一份附件已处理");
        String path = runner.request.prompt().split("<attached-file path=\"", 2)[1].split("\"", 2)[0];
        assertThat(Files.readString(originalWorkspace.resolve(path))).isEqualTo("amount\n10\n");
        assertThat(chats.messages(threadId)).hasSize(5);
        assertThat(chats.messages(threadId).getFirst().getId()).isEqualTo(first.getUserMessageId());

        runner.observer.sessionStarted("retry-codex-thread");
        runner.observer.assistantCompleted("续跑完成");
        runner.observer.completed();
        assertThat(chats.findThread("bot-1", threadId).orElseThrow().getNativeSessionId()).isNull();
        resumed.start("bot-1", threadId, "总结所有工作");
        assertThat(runner.request.workspace()).isEqualTo(movedWorkspace);
        assertThat(runner.request.recoveryHistory()).contains(Map.of("role", "assistant", "text", "续跑完成"));
    }

    @Test
    void uploadsCsvAndDownloadsTheReportFromTheOwningMessageAfterReload() throws Exception {
        String database = temp.resolve("attachments.db").toString();
        BotService bots = mock(BotService.class);
        when(bots.get("bot-1")).thenReturn(new BotRecord(
                "bot-1", "测试 Bot", "分析数据", "🤖", "#e7ebf7",
                "codex", "gpt-6.2-sol", 1, 1
        ));
        AiProviderService providers = mock(AiProviderService.class);
        when(providers.describe(false)).thenReturn(providerList());
        ChatRepository chats = new ChatRepository(database);
        AgentTurnRepository turns = new AgentTurnRepository(database, new ObjectMapper());
        AgentEventBroker events = new AgentEventBroker();
        ImmediateRunner runner = new ImmediateRunner();
        AgentTurnService service = new AgentTurnService(
                bots, providers, chats, turns, events, runner, mock(ConnectedAppsRuntimeService.class),
                new BotMemoryStore(temp.resolve("memory").toString()),
                new BotSkillStore(temp.resolve("skills").toString()),
                mock(BotMemoryTool.class),
                new BotSkillTool(new BotSkillStore(temp.resolve("skills").toString()), "8080"),
                mock(ScheduledTaskTool.class), new BotDelegationTool(bots, "8080"), new DelegationRepository(database, new ObjectMapper()),
                mock(MemoryCaptureService.class),
                temp.resolve("workspaces").toString()
        );
        ChatService conversations = new ChatService(bots, chats, turns);
        MockMvc http = MockMvcBuilders.standaloneSetup(
                new ChatController(conversations, service, turns, events), new ConversationController(conversations)
        ).setControllerAdvice(new ApiValidationExceptionHandler()).build();

        String threadId = chats.createThread("bot-1", "Sales", null).getId();
        String otherThreadId = chats.createThread("bot-1", "Other", null).getId();
        String thread = "/api/bots/bot-1/threads/" + threadId;
        byte[] csv = "sales\n10\n20\n".getBytes(StandardCharsets.UTF_8);
        http.perform(multipart(thread + "/turns")
                        .file(new MockMultipartFile("files", "../private.csv", "text/csv", csv)))
                .andExpect(status().isBadRequest());
        http.perform(multipart(thread + "/turns")
                        .file(new MockMultipartFile("files", "sales.csv", "text/csv", csv))
                        .param("text", "合计销售额并生成报告"))
                .andExpect(status().isAccepted());

        Path workspace = runner.request.workspace();
        Path batch;
        try (java.util.stream.Stream<Path> entries = Files.list(workspace)) {
            batch = entries.findFirst().orElseThrow();
        }
        Path staged = batch.resolve("input/1-sales.csv");
        assertThat(Files.readAllBytes(staged)).isEqualTo(csv);
        assertThat(runner.request.prompt()).contains("合计销售额并生成报告",
                workspace.relativize(staged).toString(), workspace.relativize(batch.resolve("output")).toString());

        String report = "# 销售报告\n\n合计：30\n";
        Path delivered = Files.writeString(batch.resolve("output/销售报告.md"), report);
        Path outside = Files.writeString(temp.resolve("private.txt"), "不属于该会话");
        Files.createSymbolicLink(batch.resolve("output/private.txt"), outside);
        runner.observer.completed();
        Files.delete(staged);
        Files.delete(delivered);

        http.perform(get(thread))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.messages.length()").value(2))
                .andExpect(jsonPath("$.data.messages[0].attachments[0].name").value("sales.csv"))
                .andExpect(jsonPath("$.data.messages[1].attachments.length()").value(1))
                .andExpect(jsonPath("$.data.messages[1].attachments[0].name").value("销售报告.md"));
        List<ChatMessageRecord> messages = chats.messages(threadId);
        String upload = downloadPath(messages.getFirst());
        String artifact = downloadPath(messages.getLast());
        http.perform(get(thread + upload)).andExpect(status().isOk()).andExpect(content().bytes(csv));
        http.perform(get(thread + artifact))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("filename*=UTF-8")))
                .andExpect(content().bytes(report.getBytes(StandardCharsets.UTF_8)));
        http.perform(get("/api/bots/bot-1/threads/" + otherThreadId + artifact))
                .andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void answersReloadedQuestionAndDownloadsTheReport(boolean async) throws Exception {
        String database = temp.resolve("questions.db").toString();
        ObjectMapper json = new ObjectMapper();
        BotService bots = mock(BotService.class);
        when(bots.get("bot-1")).thenReturn(new BotRecord(
                "bot-1", "销售分析", "分析数据", "🤖", "#e7ebf7",
                "codex", "gpt-6.2-sol", 1, 1
        ));
        AiProviderService providers = mock(AiProviderService.class);
        when(providers.describe(false)).thenReturn(providerList());
        ChatRepository chats = new ChatRepository(database);
        AgentTurnRepository turns = new AgentTurnRepository(database, json);
        AgentEventBroker events = new AgentEventBroker();
        String threadId = chats.createThread("bot-1", "Sales", null).getId();
        String otherThreadId = chats.createThread("bot-1", "Other", null).getId();
        String thread = "/api/bots/bot-1/threads/" + threadId;
        LinkedBlockingQueue<AgentEventRecord> queue = new LinkedBlockingQueue<>();
        CodexWorkspacePolicy policy = new CodexWorkspacePolicy(
                temp.resolve("workspace").toString(), temp.resolve("memory").toString(), database
        );
        CodexAgentTurnRunner runner = new CodexAgentTurnRunner(json, questionFixture().toString(), 2, policy, new AiCliRunner());

        try (AgentEventBroker.Subscription subscription = events.subscribe(threadId, event -> {
            if (List.of("question.requested", "turn.completed", "turn.failed").contains(event.getType())) {
                queue.add(event);
            }
        })) {
            AgentTurnService service = new AgentTurnService(
                    bots, providers, chats, turns, events, runner, mock(ConnectedAppsRuntimeService.class),
                    new BotMemoryStore(temp.resolve("memory").toString()),
                    new BotSkillStore(temp.resolve("skills").toString()),
                    mock(BotMemoryTool.class),
                    new BotSkillTool(new BotSkillStore(temp.resolve("skills").toString()), "8080"),
                    mock(ScheduledTaskTool.class), new BotDelegationTool(bots, "8080"), new DelegationRepository(database, new ObjectMapper()),
                    mock(MemoryCaptureService.class),
                    temp.resolve("workspace").toString()
            );
            ChatService conversations = new ChatService(bots, chats, turns);
            MockMvc http = MockMvcBuilders.standaloneSetup(
                    new ChatController(conversations, service, turns, events), new ConversationController(conversations)
            ).setControllerAdvice(new ApiValidationExceptionHandler()).build();

            byte[] csv = "order_amount,paid_amount\n10,8\n20,19\n".getBytes(StandardCharsets.UTF_8);
            String prompt = async ? "异步追问，再生成报告" : "先确认金额口径，再生成报告";
            http.perform(multipart(thread + "/turns")
                            .file(new MockMultipartFile("files", "sales.csv", "text/csv", csv))
                            .param("text", prompt))
                    .andExpect(status().isAccepted());

            AgentEventRecord question = queue.poll(5, TimeUnit.SECONDS);
            assertThat(question).isNotNull();
            assertThat(question.getType()).isEqualTo("question.requested");
            String requestId = (String) question.getData().get("requestId");
            String turnId = question.getTurnId();
            assertThat(queue.poll(2200, TimeUnit.MILLISECONDS)).isNull();

            http.perform(get(thread))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.activeTurn.id").value(turnId))
                    .andExpect(jsonPath("$.data.events[0].type").value("question.requested"))
                    .andExpect(jsonPath("$.data.events[0].data.questions[0].options[1].label").value("实收金额"))
                    .andExpect(jsonPath("$.data.events[0].data.questions[1].allowCustom").value(true));

            String answerPath = thread + "/turns/" + turnId + "/answer";
            String amount = async ? "1" : "amount";
            String title = async ? "2" : "title";
            Map<String, String> selection = Map.of(amount, "实收金额", title, "销售报告");
            String validAnswer = json.writeValueAsString(Map.of("requestId", requestId, "answers", selection));
            String invalidAnswer = json.writeValueAsString(Map.of("requestId", requestId, "answers",
                    Map.of(amount, "任意选项")));
            http.perform(post("/api/bots/bot-1/threads/" + otherThreadId + "/turns/" + turnId + "/answer")
                            .contentType(MediaType.APPLICATION_JSON).content(validAnswer))
                    .andExpect(status().isNotFound());
            http.perform(post(answerPath).contentType(MediaType.APPLICATION_JSON).content(invalidAnswer))
                    .andExpect(status().isBadRequest());
            http.perform(post(answerPath).contentType(MediaType.APPLICATION_JSON).content(validAnswer))
                    .andExpect(status().isOk());

            AgentEventRecord completed = queue.poll(5, TimeUnit.SECONDS);
            assertThat(completed).isNotNull();
            assertThat(completed.getType()).describedAs("turn output: %s", completed.getData()).isEqualTo("turn.completed");
            assertThat(completed.getTurnId()).isEqualTo(turnId);
            http.perform(post(answerPath).contentType(MediaType.APPLICATION_JSON).content(validAnswer))
                    .andExpect(status().isConflict());
            http.perform(get(thread))
                    .andExpect(jsonPath("$.data.activeTurn").isEmpty())
                    .andExpect(jsonPath("$.data.events[" + (async ? 2 : 1) + "].data.answers['" + amount + "']")
                            .value("实收金额"))
                    .andExpect(jsonPath("$.data.receipts[0].usage.inputTokens").value(async ? 50 : 30));
            List<ChatMessageRecord> messages = chats.messages(threadId);
            assertThat(messages).hasSize(2);
            http.perform(get(thread + downloadPath(messages.getLast())))
                    .andExpect(status().isOk())
                    .andExpect(content().bytes("# 销售报告\n\n合计：27\n".getBytes(StandardCharsets.UTF_8)));

            http.perform(multipart(thread + "/turns")
                            .file(new MockMultipartFile("files", "sales.csv", "text/csv", csv))
                            .param("text", prompt))
                    .andExpect(status().isAccepted());
            AgentEventRecord nextQuestion = queue.poll(5, TimeUnit.SECONDS);
            assertThat(nextQuestion).isNotNull();
            assertThat(nextQuestion.getType()).isEqualTo("question.requested");
            String nextTurn = thread + "/turns/" + nextQuestion.getTurnId();
            http.perform(post(nextTurn + "/cancel")).andExpect(status().isOk());
            http.perform(post(nextTurn + "/answer").contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of("requestId", nextQuestion.getData().get("requestId"),
                                    "answers", selection))))
                    .andExpect(status().isConflict());
            http.perform(get(thread))
                    .andExpect(jsonPath("$.data.activeTurn").isEmpty())
                    .andExpect(jsonPath("$.data.events[?(@.turnId == '%s' && @.type == 'question.requested')]",
                            nextQuestion.getTurnId()).isNotEmpty())
                    .andExpect(jsonPath("$.data.events[?(@.turnId == '%s' && @.type == 'turn.cancelled')]",
                            nextQuestion.getTurnId()).isNotEmpty());
        } finally {
            runner.close();
        }
    }

    @Test
    void remembersViaMcpAcrossConversationsWithoutSharingWithOtherBots() throws Exception {
        String database = temp.resolve("memory.db").toString();
        String notesDirectory = temp.resolve("notes").toString();
        ObjectMapper json = new ObjectMapper();
        BotService bots = mock(BotService.class);
        when(bots.get("bot-1")).thenReturn(new BotRecord(
                "bot-1", "销售", "生成报告", "🤖", "#e7ebf7", "codex", "gpt-6.2-sol", 1, 1
        ));
        when(bots.get("bot-2")).thenReturn(new BotRecord(
                "bot-2", "测试", "测试报告", "🤖", "#e7ebf7", "codex", "gpt-6.2-sol", 1, 1
        ));
        AiProviderService providers = mock(AiProviderService.class);
        when(providers.describe(false)).thenReturn(providerList());
        ChatRepository chats = new ChatRepository(database);
        AgentTurnRepository turns = new AgentTurnRepository(database, json);
        BotMemoryStore memory = new BotMemoryStore(notesDirectory);
        BotMemoryTool tool = new BotMemoryTool(memory, "8080");
        ImmediateRunner runner = new ImmediateRunner();
        AgentTurnService service = new AgentTurnService(
                bots, providers, chats, turns, new AgentEventBroker(), runner, mock(ConnectedAppsRuntimeService.class),
                memory, new BotSkillStore(temp.resolve("skills").toString()), tool,
                new BotSkillTool(new BotSkillStore(temp.resolve("skills").toString()), "8080"),
                mock(ScheduledTaskTool.class), new BotDelegationTool(bots, "8080"), new DelegationRepository(database, new ObjectMapper()),
                mock(MemoryCaptureService.class),
                temp.resolve("workspaces").toString()
        );
        MockMvc http = MockMvcBuilders.standaloneSetup(
                new BotMemoryController(bots, memory), new BotMemoryMcpController(tool)
        ).setControllerAdvice(new ApiValidationExceptionHandler()).build();

        String url = "/api/bots/bot-1/memory";
        String originalRevision = memory.get("bot-1").getRevision();
        String firstThread = chats.createThread("bot-1", "First", null).getId();
        service.start("bot-1", firstThread, "请记住我的周报格式");
        runner.observer.sessionStarted("sales-memory-session");
        String mcp = URI.create(runner.request.memoryTool().getUrl()).getPath();
        String write = json.writeValueAsString(Map.of("jsonrpc", "2.0", "id", 1, "method", "tools/call",
                "params", Map.of("name", "memory_update", "arguments", Map.of(
                        "note", "周报按实收金额统计。\napi_key: example-credential-value"))));
        http.perform(post(mcp).contentType(MediaType.APPLICATION_JSON).content(write))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.isError").value(false));
        runner.observer.assistantCompleted("已记住");
        runner.observer.completed();

        http.perform(post(mcp).contentType(MediaType.APPLICATION_JSON).content(write)).andExpect(status().isNotFound());
        assertThat(new BotMemoryStore(notesDirectory).get("bot-1").getText())
                .contains("周报按实收金额统计。", "[已隐藏凭据]").doesNotContain("example-credential-value");
        http.perform(put(url).contentType(MediaType.APPLICATION_JSON).content(
                        json.writeValueAsString(Map.of("text", "过期的编辑", "revision", originalRevision))))
                .andExpect(status().isConflict());
        http.perform(get("/api/bots/bot-2/memory")).andExpect(jsonPath("$.data.text").value(""));

        String otherThread = chats.createThread("bot-2", "Other bot", null).getId();
        service.start("bot-2", otherThread, "周报默认按什么金额口径？");
        assertThat(runner.request.memoryText()).doesNotContain("周报按实收金额统计。");
        assertThat(runner.request.recoveryHistory()).isEmpty();
        assertThat(runner.request.nativeSessionId()).isNull();
        runner.observer.assistantCompleted("请告诉我统计口径");
        runner.observer.completed();

        http.perform(put(url).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(
                        Map.of("text", "周报按订单金额统计。", "revision", memory.get("bot-1").getRevision()))))
                .andExpect(status().isOk());
        String nextMessage = "周报默认按什么金额口径？";
        service.start("bot-1", firstThread, nextMessage);
        assertThat(runner.request.nativeSessionId()).isEqualTo("sales-memory-session");
        assertThat(runner.request.memoryText()).contains("周报按订单金额统计。").doesNotContain("周报按实收金额统计。");
        assertThat(chats.messages(firstThread).getLast().getText()).isEqualTo(nextMessage);
        runner.observer.assistantCompleted("订单金额");
        runner.observer.completed();

        String secondThread = chats.createThread("bot-1", "Second", temp.resolve("project").toString()).getId();
        service.start("bot-1", secondThread, "生成周报");
        assertThat(runner.request.memoryText()).contains("周报按订单金额统计。").doesNotContain("周报按实收金额统计。");
        String activeMcp = URI.create(runner.request.memoryTool().getUrl()).getPath();
        http.perform(patch(url).contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.enabled").value(false));
        http.perform(post(activeMcp).contentType(MediaType.APPLICATION_JSON).content(write))
                .andExpect(status().isOk()).andExpect(jsonPath("$.result.isError").value(true));

        String thirdThread = chats.createThread("bot-1", "Third", null).getId();
        service.start("bot-1", thirdThread, "生成周报");
        assertThat(runner.request.memoryText()).isEmpty();
        assertThat(runner.request.memoryTool()).isNull();
        assertThat(memory.get("bot-1").getText()).contains("周报按订单金额统计。");
        http.perform(put(url).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(
                        Map.of("text", "", "revision", memory.get("bot-1").getRevision()))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.text").value(""));
        assertThat(temp.resolve("notes/bot-1/MEMORY.md")).doesNotExist();
    }

    @Test
    void conversationModelOverrideOnlyChangesThatConversationAndItsUsage() throws Exception {
        String file = temp.resolve("thread-model.db").toString();
        BotService bots = mock(BotService.class);
        BotRecord bot = new BotRecord("bot-1", "测试 Bot", "", "🤖", "#e7ebf7",
                "codex", "gpt-6.2-sol", 1, 1);
        when(bots.get(bot.getId())).thenReturn(bot);
        AiProviderService providers = mock(AiProviderService.class);
        when(providers.describe(false)).thenReturn(providerList());
        when(providers.codexBillingKind()).thenReturn("subscription");
        ObjectMapper json = new ObjectMapper();
        ChatRepository chats = new ChatRepository(file);
        AgentTurnRepository turns = new AgentTurnRepository(file, json);
        AgentEventBroker events = new AgentEventBroker();
        BotSkillStore skills = new BotSkillStore(temp.resolve("skills").toString());
        ImmediateRunner runner = new ImmediateRunner();
        AgentTurnService service = new AgentTurnService(
                bots, providers, chats, turns, events, runner, mock(ConnectedAppsRuntimeService.class),
                new BotMemoryStore(temp.resolve("memory").toString()), skills, mock(BotMemoryTool.class),
                new BotSkillTool(skills, "8080"), mock(ScheduledTaskTool.class),
                new BotDelegationTool(bots, "8080"), new DelegationRepository(file, json),
                mock(MemoryCaptureService.class), temp.resolve("workspaces").toString()
        );
        ChatService conversations = new ChatService(bots, chats, turns);
        MockMvc http = MockMvcBuilders.standaloneSetup(new ChatController(conversations, service, turns, events))
                .setControllerAdvice(new ApiValidationExceptionHandler()).build();
        String thread = chats.createThread(bot.getId(), "项目对话", null).getId();
        String otherThread = chats.createThread(bot.getId(), "另一个对话", null).getId();
        String endpoint = "/api/bots/" + bot.getId() + "/threads/" + thread + "/model";
        String override = "{\"modelId\":\"gpt-6.2-astra\"}";
        String clear = "{\"modelId\":null}";

        http.perform(put(endpoint).contentType(MediaType.APPLICATION_JSON).content(override))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.modelId").value("gpt-6.2-astra"));
        AgentTurnRecord turn = service.start(bot.getId(), thread, "测试会话模型");
        assertThat(runner.request.modelId()).isEqualTo("gpt-6.2-astra");
        assertThat(bot.getAiModel()).isEqualTo("gpt-6.2-sol");
        http.perform(put(endpoint).contentType(MediaType.APPLICATION_JSON).content(clear))
                .andExpect(status().isConflict());
        runner.observer.usageUpdated(Map.of("inputTokens", 100L, "outputTokens", 20L));
        runner.observer.assistantCompleted("完成");
        runner.observer.completed();
        assertThat(turns.eventsForTurn(thread, turn.getId()))
                .anySatisfy(event -> {
                    assertThat(event.getType()).isEqualTo("turn.usage");
                    assertThat(event.getData()).containsEntry("modelId", "gpt-6.2-astra")
                            .containsEntry("billingKind", "subscription");
                });
        service.start(bot.getId(), otherThread, "继续用 Bot 默认");
        assertThat(runner.request.modelId()).isEqualTo("gpt-6.2-sol");
        http.perform(put(endpoint).contentType(MediaType.APPLICATION_JSON).content(clear))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.modelId").isEmpty());
        service.start(bot.getId(), thread, "恢复 Bot 默认");
        assertThat(runner.request.modelId()).isEqualTo("gpt-6.2-sol");
    }

    @ParameterizedTest
    @ValueSource(strings = {"success", "cancel", "restart", "review-restart"})
    void backgroundDelegationReturnsToOriginalChatAndSurvivesRestart(String scenario) throws Exception {
        String database = temp.resolve("delegation.db").toString();
        Path workspaces = temp.resolve("workspaces");
        BotRepository botRepository = new BotRepository(database);
        botRepository.create(new BotRecord("writer", "写作 Bot", "", "🤖", "#e7ebf7", null, null, 1, 1));
        BotService bots = mock(BotService.class);
        for (BotRecord bot : botRepository.findAll()) {
            bot.setAiProviderId("codex");
            bot.setAiModel("gpt-6.2-sol");
            botRepository.update(bot);
            when(bots.get(bot.getId())).thenAnswer(call -> botRepository.find(bot.getId()).orElseThrow());
        }
        botRepository.setCoordinator("backend", true);
        botRepository.setCoordinator("frontend", true);
        botRepository.setCoordinator("backend", false);
        assertThat(botRepository.findAll().stream().filter(BotRecord::isCoordinator).map(BotRecord::getId))
                .containsExactly("frontend");
        when(bots.list()).thenAnswer(call -> botRepository.findAll());
        AiProviderService providers = mock(AiProviderService.class);
        when(providers.describe(false)).thenReturn(providerList());

        ObjectMapper json = new ObjectMapper();
        ChatRepository chats = new ChatRepository(database);
        AgentTurnRepository turns = new AgentTurnRepository(database, json);
        AgentEventBroker events = new AgentEventBroker();
        BotSkillStore skills = new BotSkillStore(temp.resolve("skills").toString());
        BotDelegationTool tool = new BotDelegationTool(bots, "8080");
        DelegationRepository delegations = new DelegationRepository(database, json);
        ImmediateRunner runner = new ImmediateRunner();
        Function<AgentTurnRepository, AgentTurnService> startService = repository -> new AgentTurnService(
                bots, providers, chats, repository, events, runner, mock(ConnectedAppsRuntimeService.class),
                new BotMemoryStore(temp.resolve("memory").toString()), skills, mock(BotMemoryTool.class),
                new BotSkillTool(skills, "8080"), mock(ScheduledTaskTool.class), tool, delegations,
                mock(MemoryCaptureService.class), workspaces.toString()
        );
        AgentTurnService service = startService.apply(turns);
        DelegationWorker worker = new DelegationWorker(delegations, turns, chats, service, events);
        MockMvc http = MockMvcBuilders.standaloneSetup(new BotDelegationMcpController(tool, json)).build();

        String sourceThread = chats.createThread("frontend", "项目任务", null).getId();
        AgentTurnRecord source = service.start("frontend", sourceThread, "并行整理接口和撰写简报", List.of(
                new MockMultipartFile("files", "api.csv", "text/csv", "path\n/v1\n".getBytes(StandardCharsets.UTF_8))));
        AgentTurnRunner.AgentTurnObserver sourceObserver = runner.observer;
        String mcp = URI.create(runner.request.delegationTool().getUrl()).getPath();
        String list = """
                {"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"list_teammates"}}
                """;
        http.perform(post(mcp).contentType(MediaType.APPLICATION_JSON).content(list))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.content[0].text",
                        org.hamcrest.Matchers.containsString("backend")));
        String dispatch = """
                {"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"delegate_tasks","arguments":{"jobs":[
                {"bot_id":"backend","task":"整理接口清单","files":["api.csv"]},
                {"bot_id":"writer","task":"撰写简报"}
                ]}}}
                """;
        String raw = http.perform(post(mcp).contentType(MediaType.APPLICATION_JSON).content(dispatch))
                .andExpect(status().isOk()).andExpect(jsonPath("$.result.isError").value(false))
                .andReturn().getResponse().getContentAsString();
        JsonNode receipt = json.readTree(json.readTree(raw).at("/result/content/0/text").asText());
        assertThat(receipt.path("status").asText()).isEqualTo("accepted");
        String childThread = receipt.at("/jobs/0/threadId").asText();
        String writerThread = receipt.at("/jobs/1/threadId").asText();
        assertThat(turns.active(childThread)).isEmpty();
        http.perform(post(mcp).contentType(MediaType.APPLICATION_JSON).content(dispatch))
                .andExpect(jsonPath("$.result.isError").value(true));

        sourceObserver.assistantCompleted("已派出");
        sourceObserver.completed();
        worker.tick();
        AgentTurnRecord child = turns.active(childThread).orElseThrow();
        AgentTurnRecord writer = turns.active(writerThread).orElseThrow();
        assertThat(child.getDelegationSourceTurnId()).isEqualTo(source.getId());
        AgentTurnRunner.AgentTurnRequest childRequest = runner.requests.get("backend");
        assertThat(childRequest.delegationTool()).isNull();
        assertThat(childRequest.workspace()).isEqualTo(workspaces.resolve("backend"));
        assertThat(childRequest.prompt()).contains("整理接口清单", "api.csv");
        assertThat(runner.requests.get("writer").prompt()).doesNotContain("api.csv");

        if ("cancel".equals(scenario)) {
            service.cancelDelegation("frontend", sourceThread, source.getId());
            worker.tick();
            assertThat(turns.find(child.getId()).orElseThrow().getStatus()).isEqualTo("cancelled");
            assertThat(turns.find(writer.getId()).orElseThrow().getStatus()).isEqualTo("cancelled");
            assertThat(turns.active(sourceThread)).isEmpty();
            assertThat(turns.visibleEvents(sourceThread).getLast().getData()).containsEntry("status", "cancelled");
            return;
        }

        if ("restart".equals(scenario)) {
            turns = new AgentTurnRepository(database, json);
            service = startService.apply(turns);
            worker = new DelegationWorker(delegations, turns, chats, service, events);
            worker.tick();
            AgentTurnRecord recoveredChild = turns.active(childThread).orElseThrow();
            assertThat(recoveredChild.getRetryOf()).isEqualTo(child.getId());
            assertThat(turns.active(writerThread).orElseThrow().getRetryOf()).isEqualTo(writer.getId());
            assertThat(runner.requests.get("backend").prompt()).contains("Check existing work");
            child = recoveredChild;
        }

        AgentTurnRecord followUp = service.start("frontend", sourceThread, "汇总时请简短");
        AgentTurnRunner.AgentTurnObserver followUpObserver = runner.observer;
        Files.writeString(workspaces.resolve("backend").resolve(child.getOutputPath()).resolve("inventory.md"), "# 接口清单");
        runner.observers.get("backend").assistantCompleted("两条接口。");
        runner.observers.get("backend").completed();
        runner.observers.get("writer").assistantCompleted("简报已写好。");
        runner.observers.get("writer").completed();
        worker.tick();
        assertThat(turns.active(sourceThread).orElseThrow().getId()).isEqualTo(followUp.getId());
        followUpObserver.assistantCompleted("会简短汇报。");
        followUpObserver.completed();

        worker.tick();
        assertThat(runner.request.prompt()).contains("两条接口。", "简报已写好。", "inventory.md");
        assertThat(runner.request.delegationTool()).isNull();
        if ("review-restart".equals(scenario)) {
            AgentTurnRecord interruptedReview = turns.active(sourceThread).orElseThrow();
            turns = new AgentTurnRepository(database, json);
            worker = new DelegationWorker(delegations, turns, chats, startService.apply(turns), events);
            worker.tick();
            assertThat(turns.active(sourceThread).orElseThrow().getRetryOf()).isEqualTo(interruptedReview.getId());
            assertThat(runner.request.recoveryHistory().stream().map(message -> message.get("text")))
                    .contains("汇总时请简短");
        }
        runner.observer.assistantCompleted("委派汇总完成。");
        runner.observer.completed();
        worker.tick();
        worker.tick();
        assertThat(chats.messages(sourceThread).stream().map(ChatMessageRecord::getText))
                .containsExactly("并行整理接口和撰写简报", "已派出", "汇总时请简短", "会简短汇报。", "委派汇总完成。");
        assertThat(delegations.activeBatches()).isEmpty();
        http.perform(post(mcp).contentType(MediaType.APPLICATION_JSON).content(list))
                .andExpect(status().isNotFound());
    }

    private Path questionFixture() throws Exception {
        Path cli = Files.writeString(temp.resolve("codex-questions"), """
                #!/usr/bin/env python3
                import csv
                import json
                import re
                import sys
                from pathlib import Path

                if sys.argv[1:] == ["mcp", "list", "--json"]:
                    print("[]")
                    sys.exit(0)

                assert 'features.default_mode_request_user_input=true' in sys.argv

                def send(**message):
                    print(json.dumps(dict(jsonrpc="2.0", **message)), flush=True)

                def usage(input_count):
                    send(method="thread/tokenUsage/updated", params={"tokenUsage": {"total": {
                        "inputTokens": input_count, "cachedInputTokens": 0, "outputTokens": input_count // 5}}})

                def finish(source, output, choice, title, input_count=30):
                    column = {"订单金额": "order_amount", "实收金额": "paid_amount"}[choice]
                    with open(source) as file:
                        total = sum(int(row[column]) for row in csv.DictReader(file))
                    (Path(output) / "report.md").write_text(f"# {title}\\n\\n合计：{total}\\n", encoding="utf-8")
                    usage(input_count)
                    send(method="item/completed", params={"item": {"type": "agentMessage", "text": "报告已生成"}})
                    send(method="turn/completed", params={"turn": {"status": "completed"}})

                for line in sys.stdin:
                    request = json.loads(line)
                    method = request.get("method")
                    rpc = request.get("id")
                    params = request.get("params", {})
                    if method == "initialize":
                        send(id=rpc, result={})
                    elif method == "config/read":
                        send(id=rpc, result={"config": {"features": {
                            "shell_tool": "features.shell_tool=false" not in sys.argv,
                            "unified_exec": "features.unified_exec=false" not in sys.argv}}})
                    elif method in ["thread/start", "thread/resume"]:
                        send(id=rpc, result={"thread": {"id": "sales-thread"},
                             "activePermissionProfile": {"id": params["permissions"]},
                             "approvalPolicy": params["approvalPolicy"]})
                    elif method == "turn/start":
                        prompt = params["input"][0]["text"]
                        assert params["threadId"] == "sales-thread"
                        if prompt.startswith("The user answered"):
                            answers = json.loads(prompt.splitlines()[-1])
                            send(id=rpc, result={"turn": {"id": "sales-continuation"}})
                            finish(source, output, answers[0]["answer"], answers[1]["answer"], 60)
                            continue
                        source = re.search(r'<attached-file path="([^"]+)"', prompt).group(1)
                        output = re.search(r'into ([^ ]+/output)', prompt).group(1)
                        send(id=rpc, result={"turn": {"id": "sales-turn"}})
                        if prompt.split("User request:", 1)[-1].lstrip().startswith("异步追问"):
                            send(method="item/completed", params={"item": {
                                "type": "agentMessage", "text": "请选择卡片里的金额类型。",
                                "delivery": "async", "questions": [
                                    {"title": "按哪列金额统计？", "options": ["订单金额", "实收金额"]},
                                    {"title": "报告用什么标题？", "options": None}]}})
                            usage(20)
                            send(method="turn/completed", params={"turn": {"status": "completed"}})
                            usage(30)
                            continue
                        send(id="sales-question", method="item/tool/requestUserInput", params={
                            "threadId": "sales-thread", "turnId": "sales-turn", "itemId": "question-1",
                            "isBlocking": True, "questions": [
                                {"id": "amount", "header": "金额口径", "question": "按哪列金额统计？",
                                 "options": [{"label": "订单金额", "description": "订单原始金额"},
                                             {"label": "实收金额", "description": "实际支付金额"}]},
                                {"id": "title", "header": "标题", "question": "报告用什么标题？"}]})
                    elif rpc == "sales-question":
                        answers = request["result"]["answers"]
                        finish(source, output, answers["amount"]["answers"][0], answers["title"]["answers"][0])
                    elif method == "turn/interrupt":
                        send(id=rpc, result={})
                """);
        assertThat(cli.toFile().setExecutable(true)).isTrue();
        return cli;
    }

    private String downloadPath(ChatMessageRecord message) {
        return "/messages/" + message.getId() + "/attachments/" + message.getAttachments().getFirst().getId();
    }

    private AiProviderListDto providerList() {
        AiProviderDto codex = new AiProviderDto(
                "codex", "Codex", true, true, "ready", "0.173.0",
                "已登录", null,
                List.of(new AiModelDto("gpt-6.2-sol", "GPT-6.2 Sol"), new AiModelDto("gpt-6.2-astra", "GPT-6.2 Astra")),
                "gpt-6.2-sol", "live", "device-code", false, true
        );
        return new AiProviderListDto(List.of(codex), Instant.now());
    }

    private static final class ImmediateRunner implements AgentTurnRunner {

        private AgentTurnObserver observer;
        private AgentTurnRequest request;
        private final Map<String, AgentTurnRequest> requests = new HashMap<>();
        private final Map<String, AgentTurnObserver> observers = new HashMap<>();

        @Override
        public AgentTurnHandle start(AgentTurnRequest request, AgentTurnObserver observer) {
            this.observer = observer;
            this.request = request;
            requests.put(request.bot().getId(), request);
            observers.put(request.bot().getId(), observer);
            return new AgentTurnHandle() {
                @Override
                public void approve(String requestId, boolean allow) {
                }

                @Override
                public void cancel() {
                }
            };
        }
    }

    private static final class CancellingRunner implements AgentTurnRunner {

        private AgentTurnObserver observer;

        @Override
        public AgentTurnHandle start(AgentTurnRequest request, AgentTurnObserver observer) {
            this.observer = observer;
            return new AgentTurnHandle() {
                @Override
                public void approve(String requestId, boolean allow) {
                }

                @Override
                public void cancel() {
                    observer.assistantDelta("不应保存");
                    observer.completed();
                }
            };
        }
    }
}
