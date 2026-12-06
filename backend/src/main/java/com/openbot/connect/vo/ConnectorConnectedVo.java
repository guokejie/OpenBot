package com.openbot.connect.vo;

import java.util.List;

import com.openbot.connect.dto.ConnectorAccountDto;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class ConnectorConnectedVo {

    private final List<ConnectorAccountVo> accounts;

    public static ConnectorConnectedVo from(List<ConnectorAccountDto> accounts) {
        return new ConnectorConnectedVo(accounts.stream().map(ConnectorAccountVo::from).toList());
    }
}
