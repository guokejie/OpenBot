package com.openbot.connect.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class ComposioSessionDto {

    private final String sessionId;
    private final String userId;
    private final String mcpUrl;
    private final String mcpType;
}
