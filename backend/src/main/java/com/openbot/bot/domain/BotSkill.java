package com.openbot.bot.domain;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class BotSkill {

    private final String name;
    private final String description;
    private final boolean enabled;
    private final String source;
    private final String revision;
    private final long createdAt;
    private final long updatedAt;
    private final List<String> warnings;
    private final String text;
    private final String body;
}
