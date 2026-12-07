package com.openbot.chat.vo;

import java.util.List;

import com.openbot.chat.domain.ChatAttachment;
import com.openbot.chat.domain.ChatMessageRecord;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class ChatMessageVo {

    private final String id;
    private final String role;
    private final String kind;
    private final String text;
    private final long createdAt;
    private final String sourceThreadId;
    private final List<ChatAttachment> attachments;

    public static ChatMessageVo from(ChatMessageRecord message) {
        return new ChatMessageVo(
                message.getId(),
                message.getRole(),
                message.getKind(),
                message.getText(),
                message.getCreatedAt(),
                message.getSourceThreadId(),
                List.copyOf(message.getAttachments())
        );
    }
}
