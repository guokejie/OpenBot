package com.openbot.connect.dto;

import java.util.List;
import java.util.Set;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class ConnectorInventoryDto {

    private final Set<String> availableProviders;
    private final List<ConnectorAccountDto> accounts;
    private final ConnectorStatusDto status;
}
