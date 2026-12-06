package com.openbot.bot.domain;

import lombok.Getter;

@Getter
public final class BotException extends RuntimeException {

    public enum Reason {
        BAD_REQUEST,
        NOT_FOUND,
        CONFLICT,
        INTERNAL
    }

    private final Reason reason;

    public BotException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }
}
