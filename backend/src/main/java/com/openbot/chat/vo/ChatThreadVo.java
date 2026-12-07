package com.openbot.chat.vo;

import java.util.List;

import com.openbot.chat.dto.ChatThreadDto;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class ChatThreadVo {

    private final String id;
    private final String botId;
    private final String title;
    private final String workspacePath;
    private final String modelId;
    private final boolean archived;
    private final long createdAt;
    private final long updatedAt;
    private final List<ChatMessageVo> messages;
    private final AgentTurnVo activeTurn;
    private final List<AgentEventVo> events;
    private final List<TurnReceiptVo> receipts;
    private final long eventCursor;

    public static ChatThreadVo from(ChatThreadDto chat) {
        return new ChatThreadVo(
                chat.getThread().getId(),
                chat.getThread().getBotId(),
                chat.getThread().getTitle(),
                chat.getThread().getWorkspacePath(),
                chat.getThread().getModelId(),
                chat.getThread().isArchived(),
                chat.getThread().getCreatedAt(),
                chat.getThread().getUpdatedAt(),
                chat.getMessages().stream().map(ChatMessageVo::from).toList(),
                chat.getActiveTurn() == null ? null : AgentTurnVo.from(chat.getActiveTurn()),
                chat.getEvents().stream().map(AgentEventVo::from).toList(),
                chat.getReceipts(),
                chat.getEventCursor()
        );
    }
}
