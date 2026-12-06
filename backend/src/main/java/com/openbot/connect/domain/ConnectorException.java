package com.openbot.connect.domain;

import lombok.Getter;

@Getter
public final class ConnectorException extends RuntimeException {

    private final Reason reason;

    public ConnectorException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public enum Reason {
        FORBIDDEN, NOT_FOUND, NOT_CONFIGURED, UPSTREAM
    }
}
