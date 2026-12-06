package com.openbot.connect.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.connect.client.GithubApiClient;
import com.openbot.connect.client.GithubDeviceClient;
import com.openbot.connect.domain.ConnectorException;
import com.openbot.connect.domain.GithubCredential;
import com.openbot.connect.domain.GithubSignInSession;
import com.openbot.connect.dto.GithubRepositoryDto;
import com.openbot.connect.dto.GithubSignInDto;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class GithubSignInServiceTest {

    private static final String TOKEN = "github_pat_service_test_token_12345";

    @Test
    void aPastedTokenIsVerifiedSavedAndNeverReturned() {
        StubGithubDeviceClient github = new StubGithubDeviceClient(false, "octocat");
        StubGithubApiClient api = new StubGithubApiClient(List.of());
        StubGithubCredentialStore credentials = new StubGithubCredentialStore(null);
        GithubSignInService service = new GithubSignInService(github, api, credentials);

        GithubSignInDto status = service.saveToken(new GithubSignInSession(), TOKEN);

        assertEquals("connected", status.getStatus());
        assertEquals("octocat", status.getLogin());
        assertEquals(TOKEN, credentials.savedToken);
    }

    @Test
    void aPersistedCredentialRestoresTheSessionAndReadsRepositories() {
        StubGithubDeviceClient github = new StubGithubDeviceClient(true, "octocat");
        GithubRepositoryDto repository = new GithubRepositoryDto("1", "octocat/hello",
                "Example", false, "Java", "main", "https://github.com/octocat/hello",
                "2026-12-05T08:00:00Z");
        StubGithubApiClient api = new StubGithubApiClient(List.of(repository));
        StubGithubCredentialStore credentials = new StubGithubCredentialStore(
                new GithubCredential(TOKEN, "octocat", Instant.now()));
        GithubSignInService service = new GithubSignInService(github, api, credentials);

        GithubSignInDto status = service.status(new GithubSignInSession());
        List<GithubRepositoryDto> repositories = service.repositories(new GithubSignInSession(), 1, 50);

        assertEquals("connected", status.getStatus());
        assertEquals("octocat/hello", repositories.getFirst().getFullName());
        assertEquals(TOKEN, api.lastToken);
    }

    @Test
    void aRefusedPersistedCredentialIsRemoved() {
        StubGithubDeviceClient github = new StubGithubDeviceClient(true, "octocat");
        StubGithubApiClient api = new StubGithubApiClient(List.of());
        api.failure = new ConnectorException(ConnectorException.Reason.FORBIDDEN,
                "GitHub 登录已失效，请重新连接");
        StubGithubCredentialStore credentials = new StubGithubCredentialStore(
                new GithubCredential(TOKEN, "octocat", Instant.now()));
        GithubSignInService service = new GithubSignInService(github, api, credentials);

        assertThrows(ConnectorException.class, () -> service.repositories(new GithubSignInSession(), 1, 50));
        assertTrue(credentials.cleared);
    }

    private static final class StubGithubDeviceClient extends GithubDeviceClient {

        private final boolean configured;
        private final String login;

        private StubGithubDeviceClient(boolean configured, String login) {
            super(RestClient.builder(), new ObjectMapper(), configured ? "test-client" : "", "read:user", "");
            this.configured = configured;
            this.login = login;
        }

        @Override
        public boolean isConfigured() {
            return configured;
        }

        @Override
        public String login(String token) {
            return login;
        }
    }

    private static final class StubGithubApiClient extends GithubApiClient {

        private final List<GithubRepositoryDto> repositories;
        private ConnectorException failure;
        private String lastToken;

        private StubGithubApiClient(List<GithubRepositoryDto> repositories) {
            super(RestClient.builder(), "");
            this.repositories = repositories;
        }

        @Override
        public List<GithubRepositoryDto> repositories(String token, int page, int perPage) {
            lastToken = token;
            if (failure != null) {
                throw failure;
            }
            return repositories;
        }
    }

    private static final class StubGithubCredentialStore extends GithubCredentialStore {

        private GithubCredential credential;
        private String savedToken;
        private boolean cleared;

        private StubGithubCredentialStore(GithubCredential credential) {
            super(new ObjectMapper(), "/private/tmp/openbot-test-credentials.enc");
            this.credential = credential;
        }

        @Override
        public synchronized GithubCredential get() {
            return credential;
        }

        @Override
        public synchronized void save(String accessToken, String login, Instant savedAt) {
            savedToken = accessToken;
            credential = new GithubCredential(accessToken, login, savedAt);
        }

        @Override
        public synchronized void clear() {
            cleared = true;
            credential = null;
        }
    }
}
