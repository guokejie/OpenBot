package com.openbot.connect.vo;

import java.util.List;

import com.openbot.connect.domain.ConnectorDefinition;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class ConnectorCardVo {

    private final String slug;
    private final String label;
    private final String blurb;
    private final List<String> categories;

    public static ConnectorCardVo from(ConnectorDefinition definition) {
        return new ConnectorCardVo(definition.getSlug(), definition.getLabel(), definition.getBlurb(),
                List.copyOf(definition.getCategories()));
    }
}
