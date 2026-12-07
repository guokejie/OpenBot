package com.openbot.chat.vo;

import com.openbot.chat.dto.ChatThreadSummaryDto;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class ChatThreadSummaryVo {

    private final String id;
    private final String botId;
    private final String title;
    private final String workspacePath;
    private final String modelId;
    private final boolean archived;
    private final String activeTurnId;
    private final String activeTurnStatus;
    private final long createdAt;
    private final long updatedAt;

    public static ChatThreadSummaryVo from(ChatThreadSummaryDto summary) {
        return new ChatThreadSummaryVo(
                summary.getThread().getId(),
                summary.getThread().getBotId(),
                summary.getThread().getTitle(),
                summary.getThread().getWorkspacePath(),
                summary.getThread().getModelId(),
                summary.getThread().isArchived(),
                summary.getActiveTurn() == null ? null : summary.getActiveTurn().getId(),
                summary.getActiveTurn() == null ? null : summary.getActiveTurn().getStatus(),
                summary.getThread().getCreatedAt(),
                summary.getThread().getUpdatedAt()
        );
    }
}
