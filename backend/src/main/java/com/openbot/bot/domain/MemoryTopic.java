package com.openbot.bot.domain;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class MemoryTopic {

    private final String name;
    private final String title;
    private final String description;
    private final String text;
    private final String revision;
    private final long updatedAt;
}
