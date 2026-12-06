package com.openbot.connect.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.openbot.connect.client.GithubApiClient;
import com.openbot.connect.client.GithubDeviceClient;
import com.openbot.connect.domain.ConnectorException;
import com.openbot.connect.domain.GithubCredential;
import com.openbot.connect.domain.GithubSignInSession;
import com.openbot.connect.dto.GithubDeviceCodeDto;
import com.openbot.connect.dto.GithubRepositoryDto;
import com.openbot.connect.dto.GithubSignInDto;
import com.openbot.connect.dto.GithubTokenPollDto;
import org.springframework.stereotype.Service;

@Service
public class GithubSignInService {

    private final GithubDeviceClient github;
    private final GithubApiClient api;
    private final GithubCredentialStore credentials;

    public GithubSignInService(GithubDeviceClient github, GithubApiClient api, GithubCredentialStore credentials) {
        this.github = github;
        this.api = api;
        this.credentials = credentials;
    }

    public GithubSignInDto status(GithubSignInSession session) {
        synchronized (session) {
            Instant now = Instant.now();
            expire(session, now);
            restorePersisted(session);
            return snapshot(session, now);
        }
    }

    public GithubSignInDto start(GithubSignInSession session) {
        if (!github.isConfigured()) {
            throw new ConnectorException(ConnectorException.Reason.NOT_CONFIGURED, "GitHub 设备码登录尚未配置");
        }
        synchronized (session) {
            expire(session, Instant.now());
            restorePersisted(session);
            if (session.getDeviceCode() == null && session.getAccessToken() == null) {
                GithubDeviceCodeDto code = github.requestCode();
                session.begin(code.getDeviceCode(), code.getUserCode(), code.getExpiresIn(), code.getInterval(), Instant.now());
            }
            return snapshot(session, Instant.now());
        }
    }

    public GithubSignInDto poll(GithubSignInSession session) {
        synchronized (session) {
            Instant now = Instant.now();
            expire(session, now);
            if (session.getDeviceCode() != null && !now.isBefore(session.getPollAt())) {
                session.waitBeforeNextPoll(now, session.getInterval());
                applyPollResult(session, github.poll(session.getDeviceCode()));
            }
            return snapshot(session, Instant.now());
        }
    }

    public GithubSignInDto cancel(GithubSignInSession session) {
        synchronized (session) {
            if (session.getDeviceCode() != null) {
                session.clearChallenge("disconnected");
            }
            return snapshot(session, Instant.now());
        }
    }

    public GithubSignInDto disconnect(GithubSignInSession session) {
        synchronized (session) {
            credentials.clear();
            session.disconnect();
            return snapshot(session, Instant.now());
        }
    }

    public GithubSignInDto saveToken(GithubSignInSession session, String rawToken) {
        String token = rawToken == null ? "" : rawToken.strip();
        if (!token.matches("[A-Za-z0-9_]{20,255}")) {
            throw new ConnectorException(ConnectorException.Reason.FORBIDDEN,
                    "请粘贴有效的 GitHub 访问令牌");
        }
        String login = github.login(token);
        synchronized (session) {
            session.connected(token, login);
            credentials.save(token, login, Instant.now());
            return snapshot(session, Instant.now());
        }
    }

    public List<GithubRepositoryDto> repositories(GithubSignInSession session, int page, int perPage) {
        if (page < 1 || perPage < 1 || perPage > 100) {
            throw new ConnectorException(ConnectorException.Reason.NOT_FOUND, "仓库分页参数无效");
        }
        synchronized (session) {
            restorePersisted(session);
            if (session.getAccessToken() == null) {
                throw new ConnectorException(ConnectorException.Reason.FORBIDDEN, "请先连接 GitHub");
            }
            try {
                return api.repositories(session.getAccessToken(), page, perPage);
            } catch (ConnectorException exception) {
                if (exception.getReason() == ConnectorException.Reason.FORBIDDEN) {
                    credentials.clear();
                    session.disconnect();
                }
                throw exception;
            }
        }
    }

    private void applyPollResult(GithubSignInSession session, GithubTokenPollDto result) {
        if (!result.getAccessToken().isBlank()) {
            try {
                String login = github.login(result.getAccessToken());
                session.connected(result.getAccessToken(), login);
                credentials.save(result.getAccessToken(), login, Instant.now());
            } catch (ConnectorException exception) {
                session.clearChallenge("disconnected");
                throw exception;
            }
            return;
        }

        switch (result.getError()) {
            case "authorization_pending" -> {
                // The current polling interval stays in effect.
            }
            case "slow_down" -> session.waitBeforeNextPoll(Instant.now(),
                    Math.max(session.getInterval() + 5, result.getInterval()));
            case "expired_token", "token_expired" -> session.clearChallenge("expired");
            case "access_denied" -> session.clearChallenge("denied");
            default -> {
                session.clearChallenge("disconnected");
                throw new ConnectorException(ConnectorException.Reason.UPSTREAM, "GitHub 未完成设备授权，请重新连接");
            }
        }
    }

    private void restorePersisted(GithubSignInSession session) {
        if (session.getDeviceCode() != null || session.getAccessToken() != null) {
            return;
        }
        try {
            GithubCredential saved = credentials.get();
            if (saved != null) {
                session.connected(saved.getAccessToken(), saved.getLogin());
            }
        } catch (IllegalStateException exception) {
            throw new ConnectorException(ConnectorException.Reason.UPSTREAM, exception.getMessage());
        }
    }

    private void expire(GithubSignInSession session, Instant now) {
        if (session.getExpiresAt() != null && !now.isBefore(session.getExpiresAt())) {
            session.clearChallenge("expired");
        }
    }

    private GithubSignInDto snapshot(GithubSignInSession session, Instant now) {
        if (session.getDeviceCode() == null) {
            return new GithubSignInDto(true, github.isConfigured(), session.getStatus(),
                    null, null, null, 0, session.getLogin());
        }
        Instant next = session.getPollAt().isBefore(session.getExpiresAt()) ? session.getPollAt() : session.getExpiresAt();
        long delay = Math.max(0, Duration.between(now, next).toMillis());
        return new GithubSignInDto(true, github.isConfigured(), session.getStatus(),
                session.getUserCode(), GithubDeviceClient.VERIFICATION_URL,
                session.getExpiresAt(), delay, null);
    }
}
