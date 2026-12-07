package com.openbot.chat.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.openbot.bot.domain.BotRecord;
import com.openbot.bot.service.BotService;
import com.openbot.chat.domain.AgentTurnRecord;
import com.openbot.chat.domain.AgentEventRecord;
import com.openbot.chat.domain.ChatException;
import com.openbot.chat.domain.ChatFile;
import com.openbot.chat.domain.ChatMessagePreview;
import com.openbot.chat.domain.ChatThreadRecord;
import com.openbot.chat.dto.ChatThreadDto;
import com.openbot.chat.dto.ChatThreadSummaryDto;
import com.openbot.chat.dto.CreateThreadDto;
import com.openbot.chat.dto.UpdateThreadDto;
import com.openbot.chat.repository.AgentTurnRepository;
import com.openbot.chat.repository.ChatRepository;
import com.openbot.chat.vo.TurnReceiptVo;
import org.springframework.stereotype.Service;

@Service
public class ChatService {

    private final BotService bots;
    private final ChatRepository chats;
    private final AgentTurnRepository turns;

    public ChatService(
            BotService bots,
            ChatRepository chats,
            AgentTurnRepository turns
    ) {
        this.bots = bots;
        this.chats = chats;
        this.turns = turns;
    }

    public Map<String, ChatMessagePreview> latestBotMessages() {
        return chats.latestBotMessages();
    }

    public List<ChatThreadSummaryDto> threads(String botId, boolean includeArchived) {
        BotRecord bot = bots.get(botId);
        List<ChatThreadRecord> existing = chats.threadsForBot(botId, includeArchived);
        if (existing.isEmpty() && chats.threadsForBot(botId, true).isEmpty()) {
            existing = List.of(chats.createThread(botId, "与 " + bot.getName() + " 的对话", null));
        }
        return existing.stream()
                .map(thread -> new ChatThreadSummaryDto(
                        thread,
                        turns.active(thread.getId()).orElse(null)
                ))
                .toList();
    }

    public ChatThreadDto thread(String botId, String threadId) {
        ChatThreadRecord thread = requireThread(botId, threadId);
        long cursor = turns.latestEventId(thread.getId());
        AgentTurnRecord activeTurn = turns.active(thread.getId()).orElse(null);
        List<AgentEventRecord> events = turns.visibleEvents(thread.getId());
        Map<String, List<AgentEventRecord>> eventsByTurn = events.stream()
                .collect(Collectors.groupingBy(AgentEventRecord::getTurnId));
        List<AgentTurnRecord> conversationTurns = turns.turnsForThread(thread.getId());
        Map<String, List<String>> activityByRequest = conversationTurns.stream()
                .collect(Collectors.groupingBy(TurnRecovery::requestId, Collectors.collectingAndThen(
                        Collectors.flatMapping(turn -> eventsByTurn.getOrDefault(turn.getId(), List.of()).stream(),
                                Collectors.toList()),
                        TurnRecovery::externalActivity
                )));
        List<TurnReceiptVo> receipts = conversationTurns.stream()
                .map(turn -> TurnReceiptAssembler.build(
                        turn,
                        eventsByTurn.getOrDefault(turn.getId(), List.of()),
                        thread.getWorkspacePath(),
                        activityByRequest.get(TurnRecovery.requestId(turn))
                ))
                .toList();
        return new ChatThreadDto(
                thread,
                chats.messages(thread.getId()),
                activeTurn,
                events,
                receipts,
                cursor
        );
    }

    public ChatFile attachment(String botId, String threadId, String messageId, String attachmentId) {
        ChatThreadRecord thread = requireThread(botId, threadId);
        return chats.attachment(thread.getId(), messageId, attachmentId)
                .orElseThrow(() -> new ChatException(ChatException.Reason.NOT_FOUND, "附件不存在"));
    }

    public ChatThreadDto create(String botId, CreateThreadDto body) {
        BotRecord bot = bots.get(botId);
        String title = title(body.getTitle(), "与 " + bot.getName() + " 的新对话");
        String workspace = workspace(body.getWorkspacePath());
        ChatThreadRecord thread = chats.createThread(botId, title, workspace);
        return thread(botId, thread.getId());
    }

    public ChatThreadSummaryDto update(String botId, String threadId, UpdateThreadDto body) {
        ChatThreadRecord current = requireThread(botId, threadId);
        String title = body.isTitleSpecified() ? title(body.getTitle(), current.getTitle()) : current.getTitle();
        String workspace = body.isWorkspacePathSpecified()
                ? workspace(body.getWorkspacePath())
                : current.getWorkspacePath();
        boolean archived = body.isArchivedSpecified() ? body.getArchived() : current.isArchived();
        boolean active = turns.active(threadId).isPresent();
        if (active && !java.util.Objects.equals(workspace, current.getWorkspacePath())) {
            throw new ChatException(ChatException.Reason.CONFLICT, "请先停止这个对话中正在运行的任务再修改工作目录");
        }
        if (archived && !current.isArchived() && active) {
            throw new ChatException(ChatException.Reason.CONFLICT, "请先停止这个对话中正在运行的任务");
        }
        ChatThreadRecord updated = chats.updateThread(threadId, title, workspace, archived);
        return new ChatThreadSummaryDto(updated, turns.active(threadId).orElse(null));
    }

    public void delete(String botId, String threadId) {
        requireThread(botId, threadId);
        if (turns.active(threadId).isPresent()) {
            throw new ChatException(ChatException.Reason.CONFLICT, "请先停止这个对话中正在运行的任务");
        }
        chats.deleteThread(threadId);
    }

    public ChatThreadRecord requireThread(String botId, String threadId) {
        bots.get(botId);
        return chats.findThread(botId, threadId)
                .orElseThrow(() -> new ChatException(ChatException.Reason.NOT_FOUND, "对话不存在"));
    }

    private String title(String raw, String fallback) {
        String value = raw == null ? fallback : raw.trim();
        if (value.isEmpty()) {
            value = fallback;
        }
        return value;
    }

    private String workspace(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) {
            return null;
        }
        if (value.equals("~")) {
            value = System.getProperty("user.home");
        } else if (value.startsWith("~/")) {
            value = System.getProperty("user.home") + value.substring(1);
        }
        try {
            Path path = Path.of(value);
            if (!path.isAbsolute()) {
                throw new ChatException(ChatException.Reason.BAD_REQUEST, "工作目录必须使用绝对路径");
            }
            Path real = path.toRealPath();
            if (!Files.isDirectory(real)) {
                throw new ChatException(ChatException.Reason.BAD_REQUEST, "工作目录不是文件夹");
            }
            if (!Files.isReadable(real)) {
                throw new ChatException(ChatException.Reason.BAD_REQUEST, "工作目录不可读取");
            }
            return real.toString();
        } catch (InvalidPathException exception) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "工作目录路径无效");
        } catch (IOException exception) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "工作目录不存在或无法访问");
        }
    }
}
