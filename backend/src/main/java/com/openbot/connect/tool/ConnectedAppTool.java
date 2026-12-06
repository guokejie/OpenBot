package com.openbot.connect.tool;

import java.util.List;
import java.util.Map;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class ConnectedAppTool {

    private final String name;
    private final String app;
    private final String composioSlug;
    private final String description;
    private final boolean readOnly;
    private final Map<String, Object> properties;
    private final List<String> required;
}
