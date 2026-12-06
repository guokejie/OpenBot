package com.openbot.ai.domain;

import lombok.Getter;

@Getter
public final class AiProviderException extends RuntimeException {

    public enum Reason {
        BAD_REQUEST,
        NOT_FOUND,
        NOT_INSTALLED,
        CONFLICT,
        INTERNAL
    }

    private final Reason reason;

    public AiProviderException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }
}
