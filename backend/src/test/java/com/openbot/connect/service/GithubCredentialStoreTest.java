package com.openbot.connect.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Instant;
import java.util.Set;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.connect.domain.GithubCredential;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GithubCredentialStoreTest {

    @TempDir
    Path directory;

    @Test
    void encryptsTheTokenAndRestoresItFromDisk() throws Exception {
        Path credentialFile = directory.resolve("github-credentials.enc");
        String token = "github_pat_fixture_token_that_must_not_be_written_in_plain_text";
        Instant savedAt = Instant.parse("2026-12-05T08:00:00Z");
        GithubCredentialStore store = new GithubCredentialStore(new ObjectMapper(), credentialFile.toString());

        store.save(token, "octocat", savedAt);

        String encrypted = Files.readString(credentialFile);
        assertFalse(encrypted.contains(token));
        assertEquals(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                Files.getPosixFilePermissions(credentialFile));

        GithubCredential restored = new GithubCredentialStore(new ObjectMapper(), credentialFile.toString()).get();
        assertEquals(token, restored.getAccessToken());
        assertEquals("octocat", restored.getLogin());
        assertEquals(savedAt, restored.getSavedAt());
    }

    @Test
    void clearingTheCredentialLeavesNoRestorableLogin() throws Exception {
        Path credentialFile = directory.resolve("github-credentials.enc");
        GithubCredentialStore store = new GithubCredentialStore(new ObjectMapper(), credentialFile.toString());
        store.save("github_pat_fixture_token_for_clear_test", "octocat", Instant.now());

        store.clear();

        assertTrue(Files.notExists(credentialFile));
        assertNull(store.get());
    }
}
