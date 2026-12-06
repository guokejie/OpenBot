package com.openbot.connect.dto;

import java.util.List;

import com.openbot.connect.domain.ConnectorDefinition;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class ConnectorCatalogDto {

    private final List<ConnectorDefinition> cards;
    private final String source;
    private final boolean stale;
}
