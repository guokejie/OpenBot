package com.openbot.bot.domain;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class BotMemory {

    private final boolean enabled;
    private final String text;
    private final String revision;
    private final int maxBytes;
    private final int maxLines;
}
