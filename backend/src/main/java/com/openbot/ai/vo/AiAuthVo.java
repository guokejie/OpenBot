package com.openbot.ai.vo;

import com.openbot.ai.dto.AiAuthDto;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class AiAuthVo {

    private final String flowId;
    private final String providerId;
    private final String phase;
    private final String verificationUrl;
    private final String userCode;
    private final String message;
    private final String expiresAt;

    public static AiAuthVo from(AiAuthDto auth) {
        return new AiAuthVo(
                auth.getFlowId(),
                auth.getProviderId(),
                auth.getPhase(),
                auth.getVerificationUrl(),
                auth.getUserCode(),
                auth.getMessage(),
                auth.getExpiresAt() == null ? null : auth.getExpiresAt().toString()
        );
    }
}
