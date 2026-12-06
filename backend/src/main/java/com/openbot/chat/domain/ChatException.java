package com.openbot.chat.domain;

import lombok.Getter;

@Getter
public final class ChatException extends RuntimeException {

    public enum Reason {
        BAD_REQUEST,
        NOT_FOUND,
        CONFLICT,
        NOT_READY,
        UPSTREAM,
        INTERNAL
    }

    private final Reason reason;

    public ChatException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }
}
