package com.openbot.bot.domain;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class BotMemory {

    private final boolean enabled;
    private final boolean autoCapture;
    private final String text;
    private final String revision;
    private final int maxBytes;
    private final int maxLines;
    private final List<MemoryTopicSummary> topics;
}
