package com.openbot.connect.vo;

import com.openbot.connect.dto.GithubSignInDto;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class GithubSignInVo {

    private final boolean configured;
    private final boolean deviceFlowConfigured;
    private final String status;
    private final String userCode;
    private final String verificationUrl;
    private final String expiresAt;
    private final long pollAfterMillis;
    private final String login;

    public static GithubSignInVo from(GithubSignInDto signIn) {
        String expiresAt = signIn.getExpiresAt() == null ? null : signIn.getExpiresAt().toString();
        return new GithubSignInVo(signIn.isConfigured(), signIn.isDeviceFlowConfigured(),
                signIn.getStatus(), signIn.getUserCode(), signIn.getVerificationUrl(),
                expiresAt, signIn.getPollAfterMillis(), signIn.getLogin());
    }
}
