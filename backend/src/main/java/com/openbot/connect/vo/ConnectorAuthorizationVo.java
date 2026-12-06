package com.openbot.connect.vo;

import com.openbot.connect.dto.ConnectorAuthorizationDto;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class ConnectorAuthorizationVo {

    private final String authorizationUrl;
    private final String connectionId;

    public static ConnectorAuthorizationVo from(ConnectorAuthorizationDto authorization) {
        return new ConnectorAuthorizationVo(authorization.getAuthorizationUrl(), authorization.getConnectionId());
    }
}
