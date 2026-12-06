package com.openbot.chat.domain;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class ChatFile {

    private final String name;
    private final byte[] content;
}
