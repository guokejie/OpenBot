package com.openbot.connect.dto;

import com.openbot.connect.domain.LocalIdentityRecord;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class ConnectorStatusDto {

    private final boolean configured;
    private final String ownerId;
    private final String composioUserId;
    private final boolean sessionReady;
    private final String mcpType;

    public static ConnectorStatusDto from(LocalIdentityRecord identity, boolean configured) {
        return new ConnectorStatusDto(
                configured,
                identity.getOwnerId(),
                identity.getComposioUserId(),
                identity.hasSession(),
                identity.getComposioMcpType()
        );
    }
}
