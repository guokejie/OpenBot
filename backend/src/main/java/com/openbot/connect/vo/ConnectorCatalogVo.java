package com.openbot.connect.vo;

import java.util.List;

import com.openbot.connect.dto.ConnectorCatalogDto;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class ConnectorCatalogVo {

    private final List<ConnectorCardVo> cards;
    private final String source;
    private final boolean stale;

    public static ConnectorCatalogVo from(ConnectorCatalogDto catalog) {
        List<ConnectorCardVo> cards = catalog.getCards().stream().map(ConnectorCardVo::from).toList();
        return new ConnectorCatalogVo(cards, catalog.getSource(), catalog.isStale());
    }
}
