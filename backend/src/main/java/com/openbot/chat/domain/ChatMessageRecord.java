package com.openbot.chat.domain;

import java.util.ArrayList;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class ChatMessageRecord {

    private String id;
    private String threadId;
    private String role;
    private String kind;
    private String text;
    private long createdAt;
    private String sourceThreadId;
    private final List<ChatAttachment> attachments = new ArrayList<>();
}
