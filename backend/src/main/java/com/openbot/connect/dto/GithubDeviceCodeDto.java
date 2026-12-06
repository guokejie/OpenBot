package com.openbot.connect.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class GithubDeviceCodeDto {

    private final String deviceCode;
    private final String userCode;
    private final int expiresIn;
    private final int interval;
}
