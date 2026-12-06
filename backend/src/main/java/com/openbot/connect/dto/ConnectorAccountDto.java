package com.openbot.connect.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class ConnectorAccountDto {

    private final String id;
    private final String provider;
    private final String alias;
    private final String status;
}
