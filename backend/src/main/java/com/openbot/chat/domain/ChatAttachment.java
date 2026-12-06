package com.openbot.chat.domain;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class ChatAttachment {

    private final String id;
    private final String name;
    private final long size;
}
