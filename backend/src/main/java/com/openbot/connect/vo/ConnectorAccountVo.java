package com.openbot.connect.vo;

import com.openbot.connect.dto.ConnectorAccountDto;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class ConnectorAccountVo {

    private final String id;
    private final String provider;
    private final String alias;
    private final String status;

    public static ConnectorAccountVo from(ConnectorAccountDto account) {
        return new ConnectorAccountVo(account.getId(), account.getProvider(), account.getAlias(), account.getStatus());
    }
}
