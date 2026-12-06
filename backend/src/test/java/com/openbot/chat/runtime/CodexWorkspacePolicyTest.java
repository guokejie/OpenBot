package com.openbot.chat.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CodexWorkspacePolicyTest {

    @TempDir
    Path temp;

    @Test
    void deniesSharedMemoryAndOtherBotWorkspacesWhileAllowingTheCurrentWorkspace() throws Exception {
        Path base = temp.toRealPath();
        Path workspaces = Files.createDirectory(base.resolve("workspaces"));
        Path memory = Files.createDirectory(base.resolve("bot memories"));
        Path database = base.resolve("app.db");
        CodexWorkspacePolicy policy = new CodexWorkspacePolicy(
                workspaces.toString(), memory.toString(), database.toString()
        );

        Path own = Files.createDirectory(workspaces.resolve("bot-b"));
        Path other = Files.createDirectory(workspaces.resolve("bot-a"));
        Path alias = Files.createSymbolicLink(base.resolve("shared"), other);
        assertThat(policy.arguments("test_profile", "bot-b", own))
                .anySatisfy(config -> assertThat(config).contains(
                        "\"" + memory + "\"=\"deny\"",
                        "\"" + workspaces + "\"=\"deny\"",
                        "\"" + own + "\"=\"write\"",
                        "\"" + database + "-wal\"=\"deny\"",
                        "network={enabled=false,allow_local_binding=false}"
                ));
        assertThatThrownBy(() -> policy.arguments("test_profile", "bot-b", other))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> policy.arguments("test_profile", "bot-b", alias))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> policy.arguments("test_profile", "bot-b", memory))
                .isInstanceOf(IllegalStateException.class);
    }
}
