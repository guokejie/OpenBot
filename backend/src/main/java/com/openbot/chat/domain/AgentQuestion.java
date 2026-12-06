package com.openbot.chat.domain;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class AgentQuestion {

    public static final int MAX_QUESTIONS = 10;
    public static final int MAX_ANSWER_LENGTH = 4_000;

    private final String id;
    private final String header;
    private final String question;
    private final List<Option> options;
    private final boolean allowCustom;

    public boolean accepts(String answer) {
        return answer != null && !answer.isBlank() && answer.length() <= MAX_ANSWER_LENGTH
                && (allowCustom || options.stream().anyMatch(option -> option.getLabel().equals(answer)));
    }

    @Getter
    @AllArgsConstructor
    public static final class Option {

        private final String label;
        private final String description;
    }
}
