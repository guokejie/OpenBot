package com.openbot.connect.domain;

import java.time.Instant;

import lombok.Getter;

@Getter
public final class GithubSignInSession {

    private String deviceCode;
    private String userCode;
    private Instant expiresAt;
    private Instant pollAt;
    private int interval;
    private String accessToken;
    private String login;
    private String status = "disconnected";

    public void begin(String newDeviceCode, String newUserCode, int expiresIn, int pollInterval, Instant now) {
        deviceCode = newDeviceCode;
        userCode = newUserCode;
        expiresAt = now.plusSeconds(expiresIn);
        interval = pollInterval;
        pollAt = now.plusSeconds(interval);
        status = "pending";
    }

    public void waitBeforeNextPoll(Instant now, int seconds) {
        interval = seconds;
        pollAt = now.plusSeconds(seconds);
    }

    public void connected(String token, String username) {
        clearChallenge("connected");
        accessToken = token;
        login = username;
    }

    public void clearChallenge(String nextStatus) {
        deviceCode = null;
        userCode = null;
        expiresAt = null;
        pollAt = null;
        interval = 0;
        status = nextStatus;
    }

    public void disconnect() {
        clearChallenge("disconnected");
        accessToken = null;
        login = null;
    }
}
