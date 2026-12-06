package com.openbot.ai.dto;

import java.time.Instant;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class AiAuthDto {

    private final String flowId;
    private final String providerId;
    private final String phase;
    private final String verificationUrl;
    private final String userCode;
    private final String message;
    private final Instant expiresAt;
}
