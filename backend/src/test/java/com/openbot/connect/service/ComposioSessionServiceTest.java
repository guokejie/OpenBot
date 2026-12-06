package com.openbot.connect.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;

import com.openbot.connect.client.ComposioClient;
import com.openbot.connect.domain.LocalIdentityRecord;
import com.openbot.connect.dto.ComposioSessionDto;
import com.openbot.connect.dto.ComposioUserCandidatesDto;
import com.openbot.connect.repository.LocalIdentityRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ComposioSessionServiceTest {

    @TempDir
    Path temp;

    @Test
    void recreatesAnExpiredSessionWithTheSameComposioUser() {
        ComposioClient client = mock(ComposioClient.class);
        LocalIdentityRepository identities = new LocalIdentityRepository(
                temp.resolve("identity.db").toString());
        ComposioSessionService service = service(client, identities);
        LocalIdentityRecord initial = identities.getOrCreate();
        when(client.discoverInstallationUsers(anySet()))
                .thenReturn(new ComposioUserCandidatesDto(Set.of(), false));
        when(client.session("trs_old")).thenReturn(Optional.empty());
        when(client.createSession(eq(initial.getComposioUserId()), anyMap()))
                .thenReturn(new ComposioSessionDto(
                        "trs_new",
                        initial.getComposioUserId(),
                        "https://mcp.composio.dev/new",
                        "http"
                ));
        identities.updateSession("trs_old", "https://mcp.composio.dev/old", "http");

        LocalIdentityRecord recreated = service.ensureSession();

        assertThat(recreated.getComposioSessionId()).isEqualTo("trs_new");
        assertThat(recreated.getComposioUserId()).isEqualTo(initial.getComposioUserId());
        verify(client).createSession(eq(initial.getComposioUserId()), anyMap());
    }

    @Test
    void reusesAValidPersistedSession() {
        ComposioClient client = mock(ComposioClient.class);
        LocalIdentityRepository identities = new LocalIdentityRepository(
                temp.resolve("reuse.db").toString());
        ComposioSessionService service = service(client, identities);
        LocalIdentityRecord initial = identities.getOrCreate();
        identities.updateSession("trs_existing", "https://mcp.composio.dev/old", "http");
        when(client.discoverInstallationUsers(anySet()))
                .thenReturn(new ComposioUserCandidatesDto(Set.of(), false));
        when(client.session("trs_existing")).thenReturn(Optional.of(new ComposioSessionDto(
                "trs_existing",
                initial.getComposioUserId(),
                "https://mcp.composio.dev/existing",
                "http"
        )));

        LocalIdentityRecord reused = service.ensureSession();

        assertThat(reused.getComposioSessionId()).isEqualTo("trs_existing");
        assertThat(reused.getComposioMcpUrl()).isEqualTo("https://mcp.composio.dev/existing");
        verify(client, never()).createSession(anyString(), anyMap());
    }

    @Test
    void adoptsOnlyOneEarlierOpenBotIdentity() {
        ComposioClient client = mock(ComposioClient.class);
        LocalIdentityRepository identities = new LocalIdentityRepository(
                temp.resolve("adopt.db").toString());
        ComposioSessionService service = service(client, identities);
        LocalIdentityRecord initial = identities.getOrCreate();
        when(client.discoverInstallationUsers(anySet()))
                .thenReturn(new ComposioUserCandidatesDto(Set.of("openbot-previous"), false));
        when(client.createSession(anyString(), anyMap()))
                .thenReturn(new ComposioSessionDto(
                        "trs_adopted",
                        "openbot-previous",
                        "https://mcp.composio.dev/adopted",
                        "http"
                ));

        LocalIdentityRecord adopted = service.ensureSession();

        assertThat(adopted.getOwnerId()).isEqualTo(initial.getOwnerId());
        assertThat(adopted.getComposioUserId()).isEqualTo("openbot-previous");
        assertThat(adopted.getComposioSessionId()).isEqualTo("trs_adopted");
    }

    @Test
    void doesNotGuessWhenTheEarlierIdentityListingWasTruncated() {
        ComposioClient client = mock(ComposioClient.class);
        LocalIdentityRepository identities = new LocalIdentityRepository(
                temp.resolve("truncated.db").toString());
        ComposioSessionService service = service(client, identities);
        LocalIdentityRecord initial = identities.getOrCreate();
        when(client.discoverInstallationUsers(anySet()))
                .thenReturn(new ComposioUserCandidatesDto(Set.of("openbot-earlier"), true));
        when(client.createSession(eq(initial.getComposioUserId()), anyMap()))
                .thenReturn(new ComposioSessionDto(
                        "trs_new",
                        initial.getComposioUserId(),
                        "https://mcp.composio.dev/new",
                        "http"
                ));

        LocalIdentityRecord created = service.ensureSession();

        assertThat(created.getComposioUserId()).isEqualTo(initial.getComposioUserId());
    }

    private ComposioSessionService service(
            ComposioClient client,
            LocalIdentityRepository identities
    ) {
        return new ComposioSessionService(client, identities, "ak_test", "", "");
    }
}
