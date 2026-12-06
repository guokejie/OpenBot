package com.openbot.chat.service;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.openbot.ai.dto.AiModelDto;
import com.openbot.ai.dto.AiProviderDto;
import com.openbot.ai.service.AiProviderService;
import com.openbot.bot.domain.BotMemory;
import com.openbot.bot.domain.BotRecord;
import com.openbot.bot.repository.BotMemoryStore;
import com.openbot.bot.repository.BotSkillStore;
import com.openbot.bot.service.BotMemoryTool;
import com.openbot.bot.service.BotSkillTool;
import com.openbot.bot.memory.MemoryCaptureService;
import com.openbot.bot.service.BotService;
import com.openbot.chat.domain.AgentEventRecord;
import com.openbot.chat.domain.AgentQuestion;
import com.openbot.chat.domain.AgentTurnRecord;
import com.openbot.chat.domain.ChatException;
import com.openbot.chat.domain.ChatFile;
import com.openbot.chat.domain.ChatMessageRecord;
import com.openbot.chat.domain.ChatThreadRecord;
import com.openbot.chat.repository.AgentTurnRepository;
import com.openbot.chat.repository.ChatRepository;
import com.openbot.chat.runtime.AgentTurnRunner;
import com.openbot.chat.runtime.McpServerMount;
import com.openbot.chat.vo.TurnDiagnosticsVo;
import com.openbot.chat.vo.TurnReceiptVo;
import com.openbot.chat.vo.AgentEventVo;
import com.openbot.connect.runtime.ConnectedAppsRuntimeService;
import com.openbot.schedule.service.ScheduledTaskTool;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class AgentTurnService {

    private static final int MESSAGE_MAX = 20_000;
    private static final int ERROR_MAX = 2_000;

    private final BotService bots;
    private final AiProviderService aiProviders;
    private final ChatRepository chats;
    private final AgentTurnRepository turns;
    private final AgentEventBroker events;
    private final AgentTurnRunner runner;
    private final ConnectedAppsRuntimeService connectedApps;
    private final BotMemoryStore memory;
    private final BotSkillStore skills;
    private final BotMemoryTool memoryTool;
    private final BotSkillTool skillTool;
    private final ScheduledTaskTool scheduleTool;
    private final MemoryCaptureService memoryCapture;
    private final String workspaceRoot;
    private final Map<String, AgentTurnRunner.AgentTurnHandle> running = new ConcurrentHashMap<>();
    private final Map<String, TurnObserver> observers = new ConcurrentHashMap<>();

    public AgentTurnService(
            BotService bots,
            AiProviderService aiProviders,
            ChatRepository chats,
            AgentTurnRepository turns,
            AgentEventBroker events,
            AgentTurnRunner runner,
            ConnectedAppsRuntimeService connectedApps,
            BotMemoryStore memory,
            BotSkillStore skills,
            BotMemoryTool memoryTool,
            BotSkillTool skillTool,
            ScheduledTaskTool scheduleTool,
            MemoryCaptureService memoryCapture,
            @Value("${openbot.workspace-root:${user.home}/.openbot/workspaces}") String workspaceRoot
    ) {
        this.bots = bots;
        this.aiProviders = aiProviders;
        this.chats = chats;
        this.turns = turns;
        this.events = events;
        this.runner = runner;
        this.connectedApps = connectedApps;
        this.memory = memory;
        this.skills = skills;
        this.memoryTool = memoryTool;
        this.skillTool = skillTool;
        this.scheduleTool = scheduleTool;
        this.memoryCapture = memoryCapture;
        this.workspaceRoot = workspaceRoot;
    }

    public AgentTurnRecord start(String botId, String threadId, String rawText) {
        return start(botId, threadId, rawText, List.of());
    }

    public AgentTurnRecord start(String botId, String threadId, String rawText, List<MultipartFile> uploads) {
        return startInternal(botId, threadId, rawText, TurnFiles.uploads(uploads), true, null, false);
    }

    public AgentTurnRecord startAutomation(String botId, String threadId, String rawText) {
        return startInternal(botId, threadId, rawText, List.of(), true, null, true);
    }

    private AgentTurnRecord startInternal(
            String botId,
            String threadId,
            String rawText,
            List<ChatFile> files,
            boolean recordUserMessage,
            String retryOf,
            boolean unattended
    ) {
        String text = rawText == null ? "" : rawText.trim();
        if (text.isEmpty() && (files == null || files.isEmpty())) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "消息不能为空");
        }
        if (text.length() > MESSAGE_MAX) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST,
                    "消息不能超过 " + MESSAGE_MAX + " 个字符");
        }

        BotRecord bot = bots.get(botId);
        ensureCodexReady(bot);
        ChatThreadRecord thread = requireThread(botId, threadId);
        long now = System.currentTimeMillis();
        AgentTurnRecord turn = turns.create(
                UUID.randomUUID().toString(),
                thread.getId(),
                thread.getNativeSessionId(),
                now,
                text,
                files,
                retryOf,
                recordUserMessage
        );
        maybeTitleThread(bot, thread, text.isEmpty() ? files.getFirst().getName() : text);
        publish(turn, "turn.started", data());

        Path workspace = thread.getWorkspacePath() == null || thread.getWorkspacePath().isBlank()
                ? Path.of(workspaceRoot).toAbsolutePath().normalize().resolve(bot.getId())
                : Path.of(thread.getWorkspacePath());
        TurnFiles turnFiles;
        try {
            turnFiles = TurnFiles.prepare(workspace, text, files);
        } catch (IOException exception) {
            failTurn(turn, "无法准备 Bot 工作目录中的附件和交付目录");
            return turns.find(turn.getId()).orElse(turn);
        }

        McpServerMount connectedAppsMount;
        McpServerMount memoryMount;
        McpServerMount skillsMount;
        McpServerMount schedulesMount;
        BotMemory notes;
        try {
            notes = memory.forTurn(bot.getId());
            connectedAppsMount = connectedApps.open(bot);
            memoryMount = notes.isEnabled() ? memoryTool.open(bot.getId(), () -> isRunning(turn.getId())) : null;
            skillsMount = skillTool.open(bot.getId(), () -> isRunning(turn.getId()));
            schedulesMount = scheduleTool.open(bot.getId(), () -> isRunning(turn.getId()));
        } catch (RuntimeException exception) {
            turnFiles.removeEmptyOutput();
            failTurn(turn, messageOf(exception));
            return turns.find(turn.getId()).orElse(turn);
        }

        TurnObserver observer = new TurnObserver(
                turn, thread, connectedAppsMount, memoryMount, skillsMount, schedulesMount, turnFiles
        );
        observers.put(turn.getId(), observer);
        try {
            AgentTurnRunner.AgentTurnHandle handle = runner.start(
                    new TurnRequest(bot, thread.getNativeSessionId(), workspace, turnFiles.prompt(),
                            connectedAppsMount, memoryMount,
                            notes.isEnabled() ? BotMemoryStore.forPrompt(notes) : "",
                            skills.forPrompt(bot.getId()), skillsMount, schedulesMount, unattended),
                    observer
            );
            if (isRunning(turn.getId())) {
                running.put(turn.getId(), handle);
            }
        } catch (RuntimeException exception) {
            observer.closeResources();
            failTurn(turn, messageOf(exception));
        }
        return turns.find(turn.getId()).orElse(turn);
    }

    public AgentTurnRecord retry(String botId, String threadId, String turnId) {
        AgentTurnRecord previous = requireTurn(botId, threadId, turnId);
        if (!"failed".equals(previous.getStatus()) && !"cancelled".equals(previous.getStatus())) {
            throw new ChatException(ChatException.Reason.CONFLICT, "只有失败或已停止的回合可以重试");
        }
        if (previous.getPromptText() == null || previous.getPromptText().isBlank()) {
            throw new ChatException(ChatException.Reason.CONFLICT, "这个回合没有可重试的原始任务");
        }
        return startInternal(
                botId,
                threadId,
                previous.getPromptText(),
                retryFiles(threadId, previous.getPromptText()),
                false,
                previous.getId(),
                false
        );
    }

    private List<ChatFile> retryFiles(String threadId, String prompt) {
        List<ChatMessageRecord> messages = chats.messages(threadId);
        for (int index = messages.size() - 1; index >= 0; index--) {
            ChatMessageRecord message = messages.get(index);
            if (!"user".equals(message.getRole()) || !prompt.equals(message.getText())
                    || message.getAttachments().isEmpty()) {
                continue;
            }
            return message.getAttachments().stream()
                    .map(attachment -> chats.attachment(
                            threadId,
                            message.getId(),
                            attachment.getId()
                    ).orElseThrow(() -> new ChatException(ChatException.Reason.NOT_FOUND, "原任务附件不存在")))
                    .toList();
        }
        return List.of();
    }

    public TurnDiagnosticsVo diagnostics(String botId, String threadId, String turnId) {
        AgentTurnRecord turn = requireTurn(botId, threadId, turnId);
        ChatThreadRecord thread = requireThread(botId, threadId);
        List<AgentEventRecord> events = turns.eventsForTurn(threadId, turnId);
        TurnReceiptVo receipt = TurnReceiptAssembler.build(turn, events, thread.getWorkspacePath());
        return new TurnDiagnosticsVo(
                receipt,
                events.stream().map(AgentEventVo::from).toList()
        );
    }

    public AgentTurnRecord get(String botId, String threadId, String turnId) {
        AgentTurnRecord turn = requireTurn(botId, threadId, turnId);
        return turn;
    }

    public AgentTurnRecord cancel(String botId, String threadId, String turnId) {
        AgentTurnRecord turn = requireTurn(botId, threadId, turnId);
        if (!turns.settle(turn, "cancelled", "已停止这个回合", turn.getAnswerText(), List.of())) {
            return turns.find(turnId).orElse(turn);
        }
        AgentTurnRunner.AgentTurnHandle handle = running.remove(turnId);
        TurnObserver observer = observers.remove(turnId);
        if (observer != null) {
            observer.closeResources();
        }
        publish(turn, "turn.cancelled", data("message", "已停止这个回合"));
        if (handle != null) {
            try {
                handle.cancel();
            } catch (RuntimeException ignored) {
                // The turn is already settled; a dead provider process needs no further action.
            }
        }
        return turns.find(turnId).orElse(turn);
    }

    public void approve(String botId, String threadId, String turnId, String requestId, Boolean allow) {
        AgentTurnRecord turn = requireTurn(botId, threadId, turnId);
        if (requestId == null || requestId.isBlank() || allow == null) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "审批决定不完整");
        }
        if (!"running".equals(turn.getStatus())) {
            throw new ChatException(ChatException.Reason.CONFLICT, "这个回合已经结束");
        }
        AgentTurnRunner.AgentTurnHandle handle = running.get(turnId);
        if (handle == null) {
            throw new ChatException(ChatException.Reason.NOT_FOUND, "审批请求已经失效");
        }
        handle.approve(requestId, allow);
    }

    public void answerQuestion(
            String botId, String threadId, String turnId, String requestId, Map<String, String> answers
    ) {
        AgentTurnRecord turn = requireTurn(botId, threadId, turnId);
        AgentTurnRunner.AgentTurnHandle handle = running.get(turnId);
        if (!"running".equals(turn.getStatus()) || handle == null) {
            throw new ChatException(ChatException.Reason.CONFLICT, "这条追问已失效");
        }
        handle.answerQuestion(requestId, answers);
    }

    private AgentTurnRecord requireTurn(String botId, String threadId, String turnId) {
        ChatThreadRecord thread = requireThread(botId, threadId);
        AgentTurnRecord turn = turns.find(turnId)
                .orElseThrow(() -> new ChatException(ChatException.Reason.NOT_FOUND, "Agent 回合不存在"));
        if (!thread.getId().equals(turn.getThreadId())) {
            throw new ChatException(ChatException.Reason.NOT_FOUND, "Agent 回合不存在");
        }
        return turn;
    }

    private ChatThreadRecord requireThread(String botId, String threadId) {
        bots.get(botId);
        return chats.findThread(botId, threadId)
                .orElseThrow(() -> new ChatException(ChatException.Reason.NOT_FOUND, "对话不存在"));
    }

    private void maybeTitleThread(BotRecord bot, ChatThreadRecord thread, String text) {
        if (!thread.getTitle().equals("与 " + bot.getName() + " 的新对话")) {
            return;
        }
        String title = text.replaceAll("\\s+", " ").trim();
        if (title.length() > 30) {
            title = title.substring(0, 30) + "…";
        }
        chats.updateThread(thread.getId(), title, thread.getWorkspacePath(), thread.isArchived());
        thread.setTitle(title);
    }

    private void ensureCodexReady(BotRecord bot) {
        if (bot.getAiProviderId() == null || bot.getAiProviderId().isBlank()
                || bot.getAiModel() == null || bot.getAiModel().isBlank()) {
            throw new ChatException(ChatException.Reason.NOT_READY, "这个 Bot 还没有配置 AI 模型");
        }
        if (!"codex".equals(bot.getAiProviderId())) {
            throw new ChatException(ChatException.Reason.NOT_READY, "当前版本仅支持 Codex 对话");
        }
        AiProviderDto provider = aiProviders.describe(false).getProviders().stream()
                .filter(candidate -> candidate.getId().equals(bot.getAiProviderId()))
                .findFirst()
                .orElseThrow(() -> new ChatException(ChatException.Reason.NOT_READY, "Codex 不可用"));
        if (!"ready".equals(provider.getState())) {
            throw new ChatException(ChatException.Reason.NOT_READY,
                    provider.getReason() == null ? "Codex 尚未就绪" : provider.getReason());
        }
        boolean offered = provider.getModels().stream()
                .map(AiModelDto::getId)
                .anyMatch(model -> model.equals(bot.getAiModel()));
        if (!offered) {
            throw new ChatException(ChatException.Reason.NOT_READY, "Bot 选择的模型当前不可用");
        }
    }

    private void failTurn(AgentTurnRecord turn, String message) {
        failTurn(turn, message, null);
    }

    private void failTurn(AgentTurnRecord turn, String message, String partialAnswer) {
        String error = clip(message, ERROR_MAX);
        if (turns.settle(turn, "failed", error, partialAnswer, List.of())) {
            running.remove(turn.getId());
            publish(turn, "turn.failed", data("message", error));
        }
    }

    private void publish(AgentTurnRecord turn, String type, Map<String, Object> data) {
        AgentEventRecord event = turns.appendEvent(
                turn.getId(),
                turn.getThreadId(),
                type,
                data,
                System.currentTimeMillis()
        );
        events.publish(event);
    }

    private final class TurnObserver implements AgentTurnRunner.AgentTurnObserver {

        private final AgentTurnRecord turn;
        private final McpServerMount connectedAppsMount;
        private final McpServerMount memoryMount;
        private final McpServerMount skillsMount;
        private final McpServerMount schedulesMount;
        private final TurnFiles files;
        private ChatThreadRecord thread;
        private volatile String finalText;
        private final java.util.concurrent.atomic.AtomicBoolean resourcesClosed =
                new java.util.concurrent.atomic.AtomicBoolean(false);

        private TurnObserver(
                AgentTurnRecord turn,
                ChatThreadRecord thread,
                McpServerMount connectedAppsMount,
                McpServerMount memoryMount,
                McpServerMount skillsMount,
                McpServerMount schedulesMount,
                TurnFiles files
        ) {
            this.turn = turn;
            this.thread = thread;
            this.connectedAppsMount = connectedAppsMount;
            this.memoryMount = memoryMount;
            this.skillsMount = skillsMount;
            this.schedulesMount = schedulesMount;
            this.files = files;
        }

        @Override
        public void sessionStarted(String nativeSessionId) {
            if (nativeSessionId == null || nativeSessionId.isBlank() || !isRunning(turn.getId())) {
                return;
            }
            turns.updateSession(turn.getId(), nativeSessionId);
            if (!nativeSessionId.equals(thread.getNativeSessionId())) {
                thread.setNativeSessionId(nativeSessionId);
                thread = chats.updateSession(thread.getId(), nativeSessionId);
            }
        }

        @Override
        public void assistantDelta(String delta) {
            if (delta == null || delta.isEmpty() || !isRunning(turn.getId())) {
                return;
            }
            turns.appendAnswer(turn.getId(), delta);
            publish(turn, "assistant.delta", data("delta", delta));
        }

        @Override
        public void assistantCompleted(String text) {
            finalText = text;
        }

        @Override
        public void toolStarted(
                String itemId,
                String tool,
                String summary,
                Map<String, Object> input
        ) {
            if (!isRunning(turn.getId())) {
                return;
            }
            Map<String, Object> event = data(
                    "itemId", itemId,
                    "tool", tool,
                    "summary", summary,
                    "input", input
            );
            publish(turn, "tool.started", event);
        }

        @Override
        public void toolCompleted(String itemId, boolean ok, Object output) {
            if (!isRunning(turn.getId())) {
                return;
            }
            publish(turn, "tool.completed", data(
                    "itemId", itemId,
                    "ok", ok,
                    "output", output
            ));
        }

        @Override
        public void usageUpdated(Map<String, Object> usage) {
            if (isRunning(turn.getId())) {
                publish(turn, "turn.usage", usage);
            }
        }

        @Override
        public void approvalRequested(
                String requestId,
                String tool,
                String summary,
                Map<String, Object> details
        ) {
            if (!isRunning(turn.getId())) {
                return;
            }
            publish(turn, "approval.requested", data(
                    "requestId", requestId,
                    "tool", tool,
                    "summary", summary,
                    "details", details
            ));
        }

        @Override
        public void approvalResolved(String requestId, boolean allow) {
            if (!isRunning(turn.getId())) {
                return;
            }
            publish(turn, "approval.resolved", data(
                    "requestId", requestId,
                    "allow", allow
            ));
        }

        @Override
        public void questionRequested(String requestId, List<AgentQuestion> questions) {
            if (isRunning(turn.getId())) {
                publish(turn, "question.requested", data("requestId", requestId, "questions", questions));
            }
        }

        @Override
        public void questionResolved(String requestId, Map<String, String> answers) {
            if (isRunning(turn.getId())) {
                publish(turn, "question.resolved", data("requestId", requestId, "answers", answers));
            }
        }

        @Override
        public void completed() {
            if (!isRunning(turn.getId())) {
                return;
            }
            AgentTurnRecord current = turns.find(turn.getId()).orElse(turn);
            String answer = finalText == null || finalText.isBlank()
                    ? current.getAnswerText()
                    : finalText;
            try {
                List<ChatFile> delivered = files.delivered();
                if ((answer == null || answer.isBlank()) && delivered.isEmpty()) {
                    failTurn(turn, "Codex 没有返回回复或交付文件");
                    return;
                }
                String text = answer == null ? "" : answer;
                if (turns.settle(turn, "completed", null, text, delivered)) {
                    running.remove(turn.getId());
                    memoryCapture.noteTurn(
                            thread.getBotId(),
                            thread.getId(),
                            thread.getTitle(),
                            turn.getPromptText(),
                            text,
                            turn.getId()
                    );
                    publish(turn, "turn.completed", data(
                            "files",
                            delivered.stream()
                                    .map(file -> Map.of(
                                            "name", file.getName(),
                                            "size", file.getContent().length
                                    ))
                                    .toList()
                    ));
                }
            } catch (IOException exception) {
                failed("无法交付 Bot 文件：" + messageOf(exception));
            } catch (ChatException exception) {
                failTurn(turn, messageOf(exception));
            } finally {
                closeResources();
            }
        }

        @Override
        public void failed(String message) {
            if (!isRunning(turn.getId())) {
                return;
            }
            AgentTurnRecord current = turns.find(turn.getId()).orElse(turn);
            try {
                failTurn(turn, message, current.getAnswerText());
            } finally {
                closeResources();
            }
        }

        private void closeResources() {
            if (resourcesClosed.compareAndSet(false, true)) {
                observers.remove(turn.getId());
                memoryTool.close(memoryMount);
                skillTool.close(skillsMount);
                scheduleTool.close(schedulesMount);
                connectedApps.close(connectedAppsMount);
                files.removeEmptyOutput();
            }
        }
    }

    private boolean isRunning(String turnId) {
        return turns.find(turnId)
                .map(turn -> "running".equals(turn.getStatus()))
                .orElse(false);
    }

    private static Map<String, Object> data(Object... pairs) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (int index = 0; index + 1 < pairs.length; index += 2) {
            Object value = pairs[index + 1];
            if (value != null) {
                values.put(String.valueOf(pairs[index]), value);
            }
        }
        return values;
    }

    private static String clip(String value, int max) {
        String oneLine = value == null ? "" : value.replaceAll("\\s+", " ").trim();
        return oneLine.length() <= max ? oneLine : oneLine.substring(0, max - 1) + "…";
    }

    private static String messageOf(Throwable exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? exception.getClass().getSimpleName() : message;
    }

    private static final class TurnRequest implements AgentTurnRunner.AgentTurnRequest {

        private final BotRecord bot;
        private final String nativeSessionId;
        private final Path workspace;
        private final String prompt;
        private final McpServerMount connectedAppsMount;
        private final McpServerMount memoryMount;
        private final McpServerMount skillsMount;
        private final McpServerMount schedulesMount;
        private final String memoryText;
        private final String skillsText;
        private final boolean unattended;

        private TurnRequest(
                BotRecord bot,
                String nativeSessionId,
                Path workspace,
                String prompt,
                McpServerMount connectedAppsMount,
                McpServerMount memoryMount,
                String memoryText,
                String skillsText,
                McpServerMount skillsMount,
                McpServerMount schedulesMount,
                boolean unattended
        ) {
            this.bot = bot;
            this.nativeSessionId = nativeSessionId;
            this.workspace = workspace;
            this.prompt = prompt;
            this.connectedAppsMount = connectedAppsMount;
            this.memoryMount = memoryMount;
            this.memoryText = memoryText;
            this.skillsText = skillsText;
            this.skillsMount = skillsMount;
            this.schedulesMount = schedulesMount;
            this.unattended = unattended;
        }

        @Override
        public BotRecord bot() {
            return bot;
        }

        @Override
        public String nativeSessionId() {
            return nativeSessionId;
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
        public McpServerMount connectedApps() {
            return connectedAppsMount;
        }

        @Override
        public McpServerMount memoryTool() {
            return memoryMount;
        }

        @Override
        public McpServerMount skillsTool() {
            return skillsMount;
        }

        @Override
        public McpServerMount schedulesTool() {
            return schedulesMount;
        }

        @Override
        public String memoryText() {
            return memoryText;
        }

        @Override
        public String skillsText() {
            return skillsText;
        }

        @Override
        public boolean unattended() {
            return unattended;
        }
    }
}
