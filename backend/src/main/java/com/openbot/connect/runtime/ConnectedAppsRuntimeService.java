package com.openbot.connect.runtime;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.openbot.bot.domain.BotRecord;
import com.openbot.chat.runtime.McpServerMount;
import com.openbot.connect.domain.ConnectorException;
import com.openbot.connect.domain.LocalIdentityRecord;
import com.openbot.connect.dto.ConnectorAccountDto;
import com.openbot.connect.service.ComposioSessionService;
import com.openbot.connect.service.ConnectorService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class ConnectedAppsRuntimeService {

    private final ConnectorService connectors;
    private final ComposioSessionService sessions;
    private final ConnectedAppsGrantRegistry grants;
    private final String port;

    public ConnectedAppsRuntimeService(
            ConnectorService connectors,
            ComposioSessionService sessions,
            ConnectedAppsGrantRegistry grants,
            @Value("${local.server.port:${server.port:8080}}") String port
    ) {
        this.connectors = connectors;
        this.sessions = sessions;
        this.grants = grants;
        this.port = port;
    }

    public McpServerMount open(BotRecord bot) {
        if (!bot.isConnectedAppsEnabled()) {
            return null;
        }
        Map<String, String> scopes = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : bot.getConnectorScopes().entrySet()) {
            if (connectors.availableProviders().contains(entry.getKey())
                    && ("read".equals(entry.getValue()) || "write".equals(entry.getValue()))) {
                scopes.put(entry.getKey(), entry.getValue());
            }
        }
        if (scopes.isEmpty()) {
            return null;
        }

        List<ConnectorAccountDto> connected = connectors.connectedAccounts(scopes.keySet());
        Map<String, List<ConnectorAccountDto>> active = new LinkedHashMap<>();
        for (ConnectorAccountDto account : connected) {
            if (!"ACTIVE".equalsIgnoreCase(account.getStatus())) {
                continue;
            }
            active.computeIfAbsent(account.getProvider(), ignored -> new ArrayList<>()).add(account);
        }
        if (active.isEmpty()) {
            throw new ConnectorException(ConnectorException.Reason.NOT_CONFIGURED,
                    "Bot 已启用连接的应用，但还没有可用的已连接账号");
        }
        scopes.keySet().retainAll(active.keySet());
        LocalIdentityRecord identity = sessions.ensureSession();
        String token = UUID.randomUUID().toString().replace("-", "");
        ConnectedAppsGrant grant = new ConnectedAppsGrant(
                token,
                bot.getId(),
                identity.getComposioMcpUrl(),
                Map.copyOf(scopes),
                Map.copyOf(active)
        );
        grants.put(grant);
        return new McpServerMount(
                "http://127.0.0.1:" + port + "/api/internal/connected-apps/mcp/" + token,
                token
        );
    }

    public void close(McpServerMount mount) {
        if (mount != null) {
            grants.remove(mount.getToken());
        }
    }
}
