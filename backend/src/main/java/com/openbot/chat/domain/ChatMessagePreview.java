package com.openbot.chat.domain;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class ChatMessagePreview {
    private final String text;
    private final long createdAt;
}
