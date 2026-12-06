package com.openbot.bot.memory;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class MemoryCaptureTurn {

    private final String prompt;
    private final String answer;
    private final String turnId;
}
