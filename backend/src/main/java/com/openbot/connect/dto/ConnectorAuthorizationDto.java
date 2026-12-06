package com.openbot.connect.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class ConnectorAuthorizationDto {

    private final String authorizationUrl;
    private final String connectionId;
}
