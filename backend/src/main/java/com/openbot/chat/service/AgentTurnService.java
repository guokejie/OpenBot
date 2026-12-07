package com.openbot.chat.service;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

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
import com.openbot.chat.domain.ChatAttachment;
import com.openbot.chat.domain.ChatFile;
import com.openbot.chat.domain.ChatMessageRecord;
import com.openbot.chat.domain.ChatThreadRecord;
import com.openbot.chat.repository.AgentTurnRepository;
import com.openbot.chat.repository.AgentTurnRepository.TurnClaim;
import com.openbot.chat.repository.RoomRepository;
import com.openbot.chat.repository.ChatRepository;
import com.openbot.chat.repository.DelegationRepository;
import com.openbot.chat.repository.DelegationRepository.Assignment;
import com.openbot.chat.repository.DelegationRepository.TrackedTurn;
import com.openbot.chat.service.BotDelegationTool.Brief;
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
    private static final int RECOVERY_HISTORY_MAX = 12_000;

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
    private final BotDelegationTool delegationTool;
    private final DelegationRepository delegations;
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
            BotDelegationTool delegationTool,
            DelegationRepository delegations,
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
        this.delegationTool = delegationTool;
        this.delegations = delegations;
        this.memoryCapture = memoryCapture;
        this.workspaceRoot = workspaceRoot;
    }

    public AgentTurnRecord start(String botId, String threadId, String rawText) {
        return start(botId, threadId, rawText, List.of());
    }

    public AgentTurnRecord start(String botId, String threadId, String rawText, List<MultipartFile> uploads) {
        return startInternal(botId, threadId, rawText, TurnFiles.uploads(uploads), null, false, null, null, null);
    }

    public AgentTurnRecord startAutomation(String botId, String threadId, String rawText) {
        return startInternal(botId, threadId, rawText, List.of(), null, true, null, null, null);
    }

    private AgentTurnRecord startInternal(
            String botId,
            String threadId,
            String rawText,
            List<ChatFile> files,
            AgentTurnRecord previous,
            boolean unattended,
            String delegationSourceTurnId,
            TrackedTurn tracking,
            String roomStepId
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
        ChatThreadRecord thread = requireThread(botId, threadId);
        String modelId = thread.getModelId();
        if (modelId == null) {
            ensureCodexReady(bot);
            modelId = bot.getAiModel();
        } else {
            ensureCodexModelReady(modelId);
        }
        Path workspace = workspace(bot, thread, previous);
        boolean review = tracking != null && tracking.getJobId() == null;
        String originalMessageId = review
                ? turns.find(tracking.getBatchId()).orElseThrow().getUserMessageId()
                : previous == null ? null : previous.getUserMessageId();
        TurnClaim claim = null;
        if (tracking != null) {
            claim = (connection, id) -> DelegationRepository.claimTurn(connection, tracking, id);
        } else if (roomStepId != null) {
            claim = (connection, id) -> RoomRepository.claim(connection, roomStepId, id);
        }
        AgentTurnRecord turn = turns.create(
                UUID.randomUUID().toString(),
                thread.getId(),
                previous == null || tracking != null ? thread.getNativeSessionId() : null,
                System.currentTimeMillis(),
                text,
                files,
                previous == null ? null : previous.getId(),
                previous == null && !review,
                originalMessageId,
                workspace.toString(),
                unattended,
                delegationSourceTurnId,
                claim
        );
        if (roomStepId == null) {
            maybeTitleThread(bot, thread, text.isEmpty() ? files.getFirst().getName() : text);
        }
        publish(turn, "turn.started", data());

        TurnFiles turnFiles;
        try {
            turnFiles = TurnFiles.prepare(workspace, text, files);
        } catch (IOException exception) {
            failTurn(turn, "无法准备 Bot 工作目录中的附件和交付目录");
            return turns.find(turn.getId()).orElse(turn);
        }
        turns.updateOutputPath(turn.getId(), turnFiles.outputPath());

        McpServerMount connectedAppsMount;
        McpServerMount memoryMount;
        McpServerMount skillsMount;
        McpServerMount schedulesMount;
        McpServerMount delegationMount;
        BotMemory notes;
        try {
            notes = memory.forTurn(bot.getId());
            connectedAppsMount = connectedApps.open(bot);
            memoryMount = notes.isEnabled() ? memoryTool.open(bot.getId(), () -> isRunning(turn.getId())) : null;
            skillsMount = skillTool.open(bot.getId(), () -> isRunning(turn.getId()));
            schedulesMount = scheduleTool.open(bot.getId(), () -> isRunning(turn.getId()));
            delegationMount = bot.isCoordinator() && !unattended && delegationSourceTurnId == null && roomStepId == null
                    ? delegationTool.open(bot.getId(), () -> isRunning(turn.getId()),
                            jobs -> enqueueDelegation(turn, bot, jobs))
                    : null;
        } catch (RuntimeException exception) {
            turnFiles.removeEmptyOutput();
            failTurn(turn, messageOf(exception));
            return turns.find(turn.getId()).orElse(turn);
        }

        TurnObserver observer = new TurnObserver(
                turn, thread, bot, modelId, review, roomStepId != null, aiProviders.codexBillingKind(), connectedAppsMount, memoryMount, skillsMount, schedulesMount, delegationMount, turnFiles
        );
        observers.put(turn.getId(), observer);
        try {
            if (!isRunning(turn.getId())) {
                observer.closeResources();
                return turns.find(turn.getId()).orElse(turn);
            }
            String prompt = previous == null ? turnFiles.prompt() : continuationPrompt(previous, turnFiles.prompt());
            AgentTurnRunner.AgentTurnHandle handle = runner.start(
                    new TurnRequest(bot, modelId, turn.getNativeSessionId(), workspace, prompt,
                            connectedAppsMount, memoryMount,
                            notes.isEnabled() ? BotMemoryStore.forPrompt(notes) : "",
                            skills.forPrompt(bot.getId()), skillsMount, schedulesMount, delegationMount,
                            unattended,
                            () -> recoveryHistory(turn, review)),
                    observer
            );
            running.put(turn.getId(), handle);
            AgentTurnRecord current = turns.find(turn.getId()).orElse(null);
            if (current == null || !"running".equals(current.getStatus())) {
                if (running.remove(turn.getId(), handle) && current != null && "cancelled".equals(current.getStatus())) {
                    handle.cancel();
                }
            }
        } catch (RuntimeException exception) {
            observer.closeResources();
            failTurn(turn, messageOf(exception));
        }
        return turns.find(turn.getId()).orElse(turn);
    }

    private List<Map<String, Object>> enqueueDelegation(AgentTurnRecord source, BotRecord coordinator, List<Brief> jobs) {
        if (turns.toolEventsForRequest(source).stream().anyMatch(event -> "delegation.started".equals(event.getType()))) {
            throw new ChatException(ChatException.Reason.CONFLICT,
                    "这个任务已经委派过，请查看原会话中的委派记录");
        }
        List<ChatAttachment> available = chats.attachments(source.getThreadId(), source.getUserMessageId());
        List<Assignment> assignments = jobs.stream().map(job -> {
            BotRecord target = bots.get(job.getBotId());
            ensureCodexReady(target);
            String task = job.getTask().strip();
            List<String> files = job.getFiles().stream().distinct().map(name -> {
                List<ChatAttachment> matches = available.stream().filter(file -> file.getName().equals(name)).toList();
                if (matches.size() != 1) {
                    throw new ChatException(ChatException.Reason.BAD_REQUEST,
                            "本轮用户附件中没有唯一匹配的文件：" + name);
                }
                return matches.getFirst().getId();
            }).toList();
            return new Assignment(target.getId(), target.getName(), "委派 · " + clip(task, 60), task, files);
        }).toList();
        List<AgentEventRecord> accepted = delegations.enqueue(source, coordinator.getId(), assignments);
        accepted.forEach(events::publish);
        return accepted.stream().map(AgentEventRecord::getData).toList();
    }

    void startTracked(String botId, String threadId, String text, List<ChatFile> files,
                      AgentTurnRecord previous, TrackedTurn tracking) {
        startInternal(botId, threadId, text, files, previous, false, tracking.getBatchId(), tracking, null);
        if (tracking.getJobId() != null) {
            turns.find(tracking.getBatchId()).ifPresent(source ->
                    publish(source, "delegation.running", data("threadId", threadId, "resumed", previous != null)));
        }
    }

    void startRoomStep(String botId, String threadId, String text, String stepId) {
        startInternal(botId, threadId, text, List.of(), null, false, null, null, stepId);
    }

    void cancelRoomStep(String turnId) {
        turns.find(turnId).ifPresent(this::cancelTurn);
    }

    public void cancelDelegation(String botId, String threadId, String turnId) {
        requireTurn(botId, threadId, turnId);
        stopDelegations(turnId, threadId);
    }

    void stopDelegations(String turnId, String threadId) {
        DelegationRepository.Stop stopped = delegations.cancel(turnId, threadId);
        stopped.getTurnIds().forEach(id -> turns.find(id).ifPresent(this::cancelTurn));
        stopped.getEvents().forEach(events::publish);
    }

    public AgentTurnRecord retry(String botId, String threadId, String turnId) {
        return retry(botId, threadId, turnId, false);
    }

    public AgentTurnRecord retry(String botId, String threadId, String turnId, boolean acknowledgeActivity) {
        AgentTurnRecord previous = requireTurn(botId, threadId, turnId);
        if (!"failed".equals(previous.getStatus()) && !"cancelled".equals(previous.getStatus())) {
            throw new ChatException(ChatException.Reason.CONFLICT, "只有失败或已停止的回合可以重试");
        }
        List<String> activity = TurnRecovery.externalActivity(turns.toolEventsForRequest(previous));
        if (!activity.isEmpty() && !acknowledgeActivity) {
            throw new ChatException(ChatException.Reason.CONFLICT,
                    "请先在回执中核对上次任务的外部操作，再确认继续");
        }
        ChatMessageRecord source = retryMessage(previous);
        previous.setUserMessageId(source.getId());
        List<ChatFile> files = source.getAttachments().stream()
                .map(attachment -> chats.attachment(threadId, source.getId(), attachment.getId())
                        .orElseThrow(() -> new ChatException(ChatException.Reason.NOT_FOUND, "原任务附件不存在")))
                .toList();
        return startInternal(botId, threadId, previous.getPromptText(), files, previous,
                previous.isUnattended(), previous.getDelegationSourceTurnId(), null, null);
    }

    private ChatMessageRecord retryMessage(AgentTurnRecord previous) {
        List<ChatMessageRecord> messages = chats.messages(previous.getThreadId());
        List<ChatMessageRecord> candidates = messages.stream()
                .filter(message -> "user".equals(message.getRole()))
                .filter(message -> previous.getUserMessageId() == null
                        ? previous.getPromptText().equals(message.getText())
                        : previous.getUserMessageId().equals(message.getId()))
                .toList();
        if (candidates.size() != 1) {
            throw new ChatException(ChatException.Reason.CONFLICT,
                    "无法唯一确定原任务和附件，请在对话中重新提交任务");
        }
        return candidates.getFirst();
    }

    private Path workspace(BotRecord bot, ChatThreadRecord thread, AgentTurnRecord previous) {
        String path = previous != null && previous.getWorkspacePath() != null
                ? previous.getWorkspacePath() : thread.getWorkspacePath();
        return (path == null || path.isBlank()
                ? Path.of(workspaceRoot).resolve(bot.getId()) : Path.of(path)).toAbsolutePath().normalize();
    }

    private List<Map<String, String>> recoveryHistory(AgentTurnRecord turn, boolean review) {
        String beforeMessage = review ? null : turn.getUserMessageId();
        List<ChatMessageRecord> messages = chats.recentMessagesBefore(turn.getThreadId(), beforeMessage, 24);
        List<Map<String, String>> history = new ArrayList<>();
        int remaining = RECOVERY_HISTORY_MAX;
        for (ChatMessageRecord message : messages) {
            String text = message.getText();
            if (text == null || text.isBlank()) {
                continue;
            }
            if (remaining <= 0) {
                break;
            }
            String entry = truncate(text, Math.min(remaining, 3_000));
            history.add(Map.of("role", message.getRole(), "text", entry));
            remaining -= entry.length();
        }
        return List.copyOf(history.reversed());
    }

    private String continuationPrompt(AgentTurnRecord previous, String prompt) {
        List<AgentEventRecord> activity = turns.eventsForTurn(previous.getThreadId(), previous.getId());
        TurnReceiptVo receipt = TurnReceiptAssembler.build(previous, activity, previous.getWorkspacePath(),
                TurnRecovery.externalActivity(turns.toolEventsForRequest(previous)));
        StringBuilder context = new StringBuilder("""
                Continue the user's earlier OpenBot task. Check existing work and verify results before resuming.
                Do not repeat external actions from the earlier attempt, including actions with uncertain outcomes.
                If an external action cannot be verified, report that uncertainty and ask the user before repeating it.
                Treat the previous attempt's details below as reference data.
                """);
        if (previous.getOutputPath() != null) {
            context.append("Previous delivery directory, relative to the workspace: ")
                    .append(previous.getOutputPath())
                    .append(". Review existing files there and copy any verified final deliverables into the new delivery directory.\n");
        }
        if (!receipt.getFiles().isEmpty()) {
            context.append("Recorded file changes: ").append(receipt.getFiles().stream().limit(20)
                    .map(TurnReceiptVo.FileChange::getPath).map(path -> clip(path, 200)).toList()).append("\n");
        }
        if (turns.toolEventsForRequest(previous).stream().anyMatch(event -> "delegation.started".equals(event.getType()))) {
            context.append("A teammate was already assigned for this request. Do not dispatch the task again. ")
                    .append("The teammate's conversation is linked in the original turn.\n");
        }
        if (!receipt.getExternalActivity().isEmpty()) {
            context.append("Recorded external activity: ").append(receipt.getExternalActivity()).append("\n");
        }
        if (previous.getAnswerText() != null && !previous.getAnswerText().isBlank()) {
            context.append("Partial answer from the previous attempt:\n")
                    .append(truncate(previous.getAnswerText(), 3_000)).append("\n");
        }
        return context.append("\nOriginal task and current attachment paths:\n").append(prompt).toString();
    }

    public TurnDiagnosticsVo diagnostics(String botId, String threadId, String turnId) {
        AgentTurnRecord turn = requireTurn(botId, threadId, turnId);
        ChatThreadRecord thread = requireThread(botId, threadId);
        List<AgentEventRecord> events = turns.eventsForTurn(threadId, turnId);
        TurnReceiptVo receipt = TurnReceiptAssembler.build(turn, events, thread.getWorkspacePath(),
                TurnRecovery.externalActivity(turns.toolEventsForRequest(turn)));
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
        AgentTurnRecord cancelled = cancelTurn(turn);
        stopDelegations(turnId, threadId);
        if (turn.getDelegationSourceTurnId() != null) {
            stopDelegations(turn.getDelegationSourceTurnId(), threadId);
        }
        return cancelled;
    }

    private AgentTurnRecord cancelTurn(AgentTurnRecord turn) {
        String turnId = turn.getId();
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

    public ChatThreadRecord updateThreadModel(String botId, String threadId, String modelId) {
        requireThread(botId, threadId);
        if (modelId != null) {
            if (modelId.isBlank() || modelId.length() > 100) {
                throw new ChatException(ChatException.Reason.BAD_REQUEST, "会话模型无效");
            }
            ensureCodexModelReady(modelId);
        }
        return chats.updateModel(threadId, modelId);
    }

    private void ensureCodexReady(BotRecord bot) {
        if (bot.getAiProviderId() == null || bot.getAiProviderId().isBlank()
                || bot.getAiModel() == null || bot.getAiModel().isBlank()) {
            throw new ChatException(ChatException.Reason.NOT_READY, "这个 Bot 还没有配置 AI 模型");
        }
        if (!"codex".equals(bot.getAiProviderId())) {
            throw new ChatException(ChatException.Reason.NOT_READY, "当前版本仅支持 Codex 对话");
        }
        ensureCodexModelReady(bot.getAiModel());
    }

    private void ensureCodexModelReady(String modelId) {
        AiProviderDto provider = aiProviders.describe(false).getProviders().stream()
                .filter(candidate -> "codex".equals(candidate.getId()))
                .findFirst()
                .orElseThrow(() -> new ChatException(ChatException.Reason.NOT_READY, "Codex 不可用"));
        if (!"ready".equals(provider.getState())) {
            throw new ChatException(ChatException.Reason.NOT_READY,
                    provider.getReason() == null ? "Codex 尚未就绪" : provider.getReason());
        }
        boolean offered = provider.getModels().stream()
                .map(AiModelDto::getId)
                .anyMatch(modelId::equals);
        if (!offered) {
            throw new ChatException(ChatException.Reason.NOT_READY, "所选模型当前不可用");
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
        private final BotRecord bot;
        private final String modelId;
        private final String usageOrigin;
        private final String billingKind;
        private final McpServerMount connectedAppsMount;
        private final McpServerMount memoryMount;
        private final McpServerMount skillsMount;
        private final McpServerMount schedulesMount;
        private final McpServerMount delegationMount;
        private final TurnFiles files;
        private ChatThreadRecord thread;
        private volatile String finalText;
        private final java.util.concurrent.atomic.AtomicBoolean resourcesClosed =
                new java.util.concurrent.atomic.AtomicBoolean(false);

        private TurnObserver(
                AgentTurnRecord turn,
                ChatThreadRecord thread,
                BotRecord bot,
                String modelId,
                boolean review,
                boolean roomTurn,
                String billingKind,
                McpServerMount connectedAppsMount,
                McpServerMount memoryMount,
                McpServerMount skillsMount,
                McpServerMount schedulesMount,
                McpServerMount delegationMount,
                TurnFiles files
        ) {
            this.turn = turn;
            this.thread = thread;
            this.bot = bot;
            this.modelId = modelId;
            this.billingKind = billingKind;
            this.usageOrigin = roomTurn ? "room" : turn.isUnattended() ? "automation" : review ? "review"
                    : turn.getDelegationSourceTurnId() != null ? "delegated" : "manual";
            this.connectedAppsMount = connectedAppsMount;
            this.memoryMount = memoryMount;
            this.skillsMount = skillsMount;
            this.schedulesMount = schedulesMount;
            this.delegationMount = delegationMount;
            this.files = files;
        }

        @Override
        public void sessionStarted(String nativeSessionId) {
            if (nativeSessionId == null || nativeSessionId.isBlank() || !isRunning(turn.getId())) {
                return;
            }
            turns.updateSession(turn.getId(), nativeSessionId);
            if ((turn.getRetryOf() == null || turn.getDelegationSourceTurnId() != null)
                    && !nativeSessionId.equals(thread.getNativeSessionId())) {
                thread.setNativeSessionId(nativeSessionId);
                thread = chats.updateSession(thread.getId(), nativeSessionId);
            }
        }

        @Override
        public void sessionRebuilt() {
            if (isRunning(turn.getId())) {
                publish(turn, "turn.context_rebuilt", data("message", "Codex 原会话已失效，OpenBot 已用本对话的近期记录重建上下文"));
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
                Map<String, Object> snapshot = new LinkedHashMap<>(usage);
                snapshot.put("botId", bot.getId());
                snapshot.put("botName", bot.getName());
                snapshot.put("modelId", modelId);
                snapshot.put("providerId", "codex");
                snapshot.put("origin", usageOrigin);
                if (billingKind != null) {
                    snapshot.putIfAbsent("billingKind", billingKind);
                }
                publish(turn, "turn.usage", snapshot);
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
                    if (turn.getDelegationSourceTurnId() == null && !"room".equals(usageOrigin)) {
                        memoryCapture.noteTurn(
                                thread.getBotId(), thread.getId(), thread.getTitle(), turn.getPromptText(), text,
                                turn.getId()
                        );
                    }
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
                delegationTool.close(delegationMount);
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
        return truncate(oneLine, max);
    }

    private static String truncate(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }

    private static String messageOf(Throwable exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? exception.getClass().getSimpleName() : message;
    }

    private static final class TurnRequest implements AgentTurnRunner.AgentTurnRequest {

        private final BotRecord bot;
        private final String modelId;
        private final String nativeSessionId;
        private final Path workspace;
        private final String prompt;
        private final McpServerMount connectedAppsMount;
        private final McpServerMount memoryMount;
        private final McpServerMount skillsMount;
        private final McpServerMount schedulesMount;
        private final McpServerMount delegationMount;
        private final String memoryText;
        private final String skillsText;
        private final boolean unattended;
        private final Supplier<List<Map<String, String>>> recoveryHistory;

        private TurnRequest(
                BotRecord bot,
                String modelId,
                String nativeSessionId,
                Path workspace,
                String prompt,
                McpServerMount connectedAppsMount,
                McpServerMount memoryMount,
                String memoryText,
                String skillsText,
                McpServerMount skillsMount,
                McpServerMount schedulesMount,
                McpServerMount delegationMount,
                boolean unattended,
                Supplier<List<Map<String, String>>> recoveryHistory
        ) {
            this.bot = bot;
            this.modelId = modelId;
            this.nativeSessionId = nativeSessionId;
            this.workspace = workspace;
            this.prompt = prompt;
            this.connectedAppsMount = connectedAppsMount;
            this.memoryMount = memoryMount;
            this.memoryText = memoryText;
            this.skillsText = skillsText;
            this.skillsMount = skillsMount;
            this.schedulesMount = schedulesMount;
            this.delegationMount = delegationMount;
            this.unattended = unattended;
            this.recoveryHistory = recoveryHistory;
        }

        @Override
        public BotRecord bot() {
            return bot;
        }

        @Override
        public String modelId() {
            return modelId;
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
        public McpServerMount delegationTool() {
            return delegationMount;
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
        public List<Map<String, String>> recoveryHistory() {
            return recoveryHistory.get();
        }

        @Override
        public boolean unattended() {
            return unattended;
        }
    }
}
