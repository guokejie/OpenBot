package com.openbot.connect.vo;

import com.openbot.connect.dto.ConnectorStatusDto;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class ConnectorStatusVo {

    private final boolean configured;
    private final String ownerId;
    private final String composioUserId;
    private final boolean sessionReady;
    private final String mcpType;

    public static ConnectorStatusVo from(ConnectorStatusDto status) {
        return new ConnectorStatusVo(
                status.isConfigured(),
                status.getOwnerId(),
                status.getComposioUserId(),
                status.isSessionReady(),
                status.getMcpType()
        );
    }
}
