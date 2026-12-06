package com.openbot.ai.domain;

import java.time.Instant;

import lombok.Getter;

@Getter
public final class AiAuthSession {

    private final String flowId;
    private final String providerId;
    private final Instant startedAt;
    private final Instant expiresAt;
    private final Process process;
    private final StringBuilder output = new StringBuilder();
    private volatile String verificationUrl;
    private volatile String userCode;
    private volatile String phase = "waiting";
    private volatile String message;

    public AiAuthSession(String flowId, String providerId, Instant startedAt, Instant expiresAt, Process process) {
        this.flowId = flowId;
        this.providerId = providerId;
        this.startedAt = startedAt;
        this.expiresAt = expiresAt;
        this.process = process;
    }

    public synchronized void appendOutput(String line) {
        if (output.length() < 64_000) {
            output.append(line).append('\n');
        }
    }

    public synchronized String output() {
        return output.toString();
    }

    public void setPrompt(String verificationUrl, String userCode) {
        if (verificationUrl != null) {
            this.verificationUrl = verificationUrl;
        }
        if (userCode != null) {
            this.userCode = userCode;
        }
    }

    public void finish(String phase, String message) {
        this.phase = phase;
        this.message = message;
    }
}
