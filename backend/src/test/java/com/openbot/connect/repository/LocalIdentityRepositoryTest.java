package com.openbot.connect.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;

import com.openbot.connect.domain.LocalIdentityRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LocalIdentityRepositoryTest {

    @TempDir
    Path temp;

    @Test
    void keepsTheSameOwnerAndComposioUserAcrossRestarts() {
        String database = temp.resolve("identity.db").toString();
        LocalIdentityRepository first = new LocalIdentityRepository(database);
        LocalIdentityRecord created = first.getOrCreate();

        LocalIdentityRepository reopened = new LocalIdentityRepository(database);
        LocalIdentityRecord loaded = reopened.getOrCreate();

        assertThat(loaded.getOwnerId()).isEqualTo(created.getOwnerId());
        assertThat(loaded.getComposioUserId()).isEqualTo(created.getComposioUserId());
        assertThat(loaded.getOwnerId()).startsWith("openbot_owner_");
        assertThat(loaded.getComposioUserId()).startsWith("openbot_");
    }

    @Test
    void persistsAndClearsAReusableSession() {
        LocalIdentityRepository repository = new LocalIdentityRepository(
                temp.resolve("session.db").toString());
        LocalIdentityRecord identity = repository.getOrCreate();

        LocalIdentityRecord saved = repository.updateSession(
                "trs_123",
                "https://mcp.composio.dev/session",
                "http"
        );

        assertThat(saved.hasSession()).isTrue();
        assertThat(saved.getComposioUserId()).isEqualTo(identity.getComposioUserId());

        repository.clearSession();
        LocalIdentityRecord cleared = repository.getOrCreate();
        assertThat(cleared.hasSession()).isFalse();
        assertThat(cleared.getComposioUserId()).isEqualTo(identity.getComposioUserId());
    }
}
