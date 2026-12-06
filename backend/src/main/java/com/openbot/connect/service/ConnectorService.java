package com.openbot.connect.service;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.openbot.connect.client.ComposioClient;
import com.openbot.connect.domain.ConnectorException;
import com.openbot.connect.domain.LocalIdentityRecord;
import com.openbot.connect.dto.ConnectorAccountDto;
import com.openbot.connect.dto.ConnectorAuthorizationDto;
import com.openbot.connect.dto.ConnectorInventoryDto;
import com.openbot.connect.dto.ConnectorStatusDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class ConnectorService {

    private final ComposioClient composio;
    private final ComposioSessionService sessions;
    private final Map<String, String> authConfigs;
    private final Set<String> availableProviders;

    public ConnectorService(
            ComposioClient composio,
            ComposioSessionService sessions,
            @Value("${openbot.composio.api-key}") String apiKey,
            @Value("${openbot.composio.github-auth-config-id}") String githubAuthConfig,
            @Value("${openbot.composio.gmail-auth-config-id}") String gmailAuthConfig) {
        this.composio = composio;
        this.sessions = sessions;
        this.authConfigs = Map.of("github", githubAuthConfig, "gmail", gmailAuthConfig);
        Set<String> providers = new HashSet<>();
        if (!apiKey.isBlank()) {
            authConfigs.forEach((provider, config) -> {
                if (!config.isBlank()) {
                    providers.add(provider);
                }
            });
        }
        this.availableProviders = Set.copyOf(providers);
    }

    public ConnectorInventoryDto list() {
        return new ConnectorInventoryDto(availableProviders, connectedAccounts(), status());
    }

    public List<ConnectorAccountDto> connectedAccounts() {
        LocalIdentityRecord identity = sessions.identity();
        return composio.accounts(identity.getComposioUserId(), availableProviders);
    }

    public List<ConnectorAccountDto> connectedAccounts(Set<String> providers) {
        if (providers.isEmpty()) {
            return List.of();
        }
        LocalIdentityRecord identity = sessions.identity();
        return composio.accounts(identity.getComposioUserId(), providers);
    }

    public ConnectorAuthorizationDto authorize(String provider) {
        if (!authConfigs.containsKey(provider)) {
            throw new ConnectorException(ConnectorException.Reason.NOT_FOUND, "不支持该连接器");
        }
        if (!availableProviders.contains(provider)) {
            throw new ConnectorException(ConnectorException.Reason.NOT_CONFIGURED, "该连接器尚未配置");
        }
        LocalIdentityRecord identity = sessions.identity();
        return composio.authorize(identity.getComposioUserId(), authConfigs.get(provider));
    }

    public void completeAuthorization(String sessionUri) {
        if (availableProviders.isEmpty() || sessionUri.isBlank() || sessionUri.length() > 4096) {
            throw new ConnectorException(ConnectorException.Reason.FORBIDDEN, "授权会话无效");
        }
        LocalIdentityRecord identity = sessions.identity();
        composio.completeAuthorization(identity.getComposioUserId(), sessionUri);
    }

    public void disconnect(String provider, String id) {
        if (!availableProviders.contains(provider) || !id.matches("[A-Za-z0-9_-]{1,128}")) {
            throw accountNotFound();
        }
        LocalIdentityRecord identity = sessions.identity();
        boolean owned = composio.accounts(identity.getComposioUserId(), Set.of(provider))
                .stream().anyMatch(account -> id.equals(account.getId()));
        if (!owned) {
            throw accountNotFound();
        }
        composio.disconnect(id);
    }

    public ConnectorStatusDto status() {
        return ConnectorStatusDto.from(sessions.identity(), sessions.configured());
    }

    public ConnectorStatusDto ensureSession() {
        return ConnectorStatusDto.from(sessions.ensureSession(), sessions.configured());
    }

    public Set<String> availableProviders() {
        return availableProviders;
    }

    private ConnectorException accountNotFound() {
        return new ConnectorException(ConnectorException.Reason.NOT_FOUND, "连接不存在");
    }
}
