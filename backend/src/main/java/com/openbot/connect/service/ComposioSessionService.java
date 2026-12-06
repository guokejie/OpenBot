package com.openbot.connect.service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import com.openbot.connect.client.ComposioClient;
import com.openbot.connect.domain.ConnectorException;
import com.openbot.connect.domain.LocalIdentityRecord;
import com.openbot.connect.dto.ComposioSessionDto;
import com.openbot.connect.dto.ComposioUserCandidatesDto;
import com.openbot.connect.repository.LocalIdentityRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class ComposioSessionService {

    private final ComposioClient composio;
    private final LocalIdentityRepository identities;
    private final String apiKey;
    private final Map<String, String> authConfigs;

    public ComposioSessionService(
            ComposioClient composio,
            LocalIdentityRepository identities,
            @Value("${openbot.composio.api-key}") String apiKey,
            @Value("${openbot.composio.github-auth-config-id}") String githubAuthConfig,
            @Value("${openbot.composio.gmail-auth-config-id}") String gmailAuthConfig
    ) {
        this.composio = composio;
        this.identities = identities;
        this.apiKey = apiKey == null ? "" : apiKey.strip();
        Map<String, String> configured = new LinkedHashMap<>();
        if (githubAuthConfig != null && !githubAuthConfig.isBlank()) {
            configured.put("github", githubAuthConfig.strip());
        }
        if (gmailAuthConfig != null && !gmailAuthConfig.isBlank()) {
            configured.put("gmail", gmailAuthConfig.strip());
        }
        this.authConfigs = Map.copyOf(configured);
    }

    public LocalIdentityRecord identity() {
        return identities.getOrCreate();
    }

    public boolean configured() {
        return !apiKey.isBlank();
    }

    public synchronized LocalIdentityRecord ensureSession() {
        requireConfigured();
        LocalIdentityRecord identity = identities.getOrCreate();
        identity = adoptEarlierInstallation(identity);
        if (identity.hasSession()) {
            Optional<ComposioSessionDto> current = composio.session(identity.getComposioSessionId());
            if (current.isPresent()) {
                ComposioSessionDto session = current.get();
                if (session.getUserId().isBlank()
                        || identity.getComposioUserId().equals(session.getUserId())) {
                    return identities.updateSession(
                            session.getSessionId(),
                            session.getMcpUrl(),
                            session.getMcpType()
                    );
                }
            }
            identities.clearSession();
            identity = identities.getOrCreate();
        }

        ComposioSessionDto created = composio.createSession(
                identity.getComposioUserId(),
                authConfigs
        );
        if (!created.getUserId().isBlank()
                && !identity.getComposioUserId().equals(created.getUserId())) {
            throw new ConnectorException(ConnectorException.Reason.UPSTREAM,
                    "Composio 返回了其他用户的连接会话");
        }
        return identities.updateSession(
                created.getSessionId(),
                created.getMcpUrl(),
                created.getMcpType()
        );
    }

    public void invalidateSession() {
        identities.clearSession();
    }

    private LocalIdentityRecord adoptEarlierInstallation(LocalIdentityRecord identity) {
        try {
            ComposioUserCandidatesDto candidates = composio.discoverInstallationUsers(authConfigs.keySet());
            if (!candidates.isTruncated()
                    && candidates.getUserIds().size() == 1
                    && !candidates.getUserIds().contains(identity.getComposioUserId())) {
                String previous = candidates.getUserIds().iterator().next();
                log.info("Adopting the single earlier OpenBot Composio identity");
                return identities.updateComposioUser(previous);
            }
            return identity;
        } catch (ConnectorException exception) {
            if (exception.getReason() != ConnectorException.Reason.UPSTREAM) {
                throw exception;
            }
            log.warn("Could not inspect earlier OpenBot identities; keeping the stable local identity");
            return identity;
        }
    }

    private void requireConfigured() {
        if (!configured()) {
            throw new ConnectorException(ConnectorException.Reason.NOT_CONFIGURED,
                    "尚未配置 COMPOSIO_API_KEY");
        }
    }
}
