package com.openbot.connect.domain;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class ConnectorDefinition {

    private final String slug;
    private final String label;
    private final String blurb;
    private final List<String> categories;
}
