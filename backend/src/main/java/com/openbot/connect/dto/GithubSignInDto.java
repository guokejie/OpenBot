package com.openbot.connect.dto;

import java.time.Instant;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class GithubSignInDto {

    private final boolean configured;
    private final boolean deviceFlowConfigured;
    private final String status;
    private final String userCode;
    private final String verificationUrl;
    private final Instant expiresAt;
    private final long pollAfterMillis;
    private final String login;
}
