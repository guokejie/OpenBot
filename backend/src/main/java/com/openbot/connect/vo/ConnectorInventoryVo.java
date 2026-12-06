package com.openbot.connect.vo;

import java.util.List;
import java.util.Set;

import com.openbot.connect.dto.ConnectorInventoryDto;
import com.openbot.connect.dto.ConnectorStatusDto;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class ConnectorInventoryVo {

    private final Set<String> availableProviders;
    private final List<ConnectorAccountVo> accounts;
    private final ConnectorStatusVo status;

    public static ConnectorInventoryVo from(ConnectorInventoryDto inventory) {
        List<ConnectorAccountVo> accounts = inventory.getAccounts().stream()
                .map(ConnectorAccountVo::from)
                .toList();
        ConnectorStatusDto status = inventory.getStatus();
        return new ConnectorInventoryVo(
                Set.copyOf(inventory.getAvailableProviders()),
                accounts,
                ConnectorStatusVo.from(status)
        );
    }
}
