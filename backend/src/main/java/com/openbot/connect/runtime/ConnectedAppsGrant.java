package com.openbot.connect.runtime;

import java.util.List;
import java.util.Map;

import com.openbot.connect.dto.ConnectorAccountDto;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class ConnectedAppsGrant {

    private final String token;
    private final String botId;
    private final String mcpUrl;
    private final Map<String, String> scopes;
    private final Map<String, List<ConnectorAccountDto>> accounts;
}
