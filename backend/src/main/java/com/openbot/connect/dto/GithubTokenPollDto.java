package com.openbot.connect.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class GithubTokenPollDto {

    private final String accessToken;
    private final String error;
    private final int interval;
}
