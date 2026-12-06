package com.openbot.connect.domain;

import java.time.Instant;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class GithubCredential {

    private final String accessToken;
    private final String login;
    private final Instant savedAt;
}
