package com.openbot.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.Set;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.ai.dto.AiAuthDto;
import com.openbot.ai.dto.AiProviderDto;
import com.openbot.ai.dto.AiProviderListDto;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AiProviderServiceTest {

    @TempDir
    Path temp;

    @Test
    void detectsInstalledClisAndKeepsModelFallbacks() throws Exception {
        Path codex = executable("fake-codex", """
                #!/bin/sh
                case "$1" in
                  --version) echo "codex-cli 0.173.0";;
                  login)
                    if [ "$2" = "status" ]; then
                      echo "Not logged in"
                      exit 1
                    fi
                    ;;
                  app-server) exit 1;;
                esac
                """);
        Path kimi = executable("fake-kimi", """
                #!/bin/sh
                if [ "$1" = "--version" ]; then
                  echo "kimi-code 2.5.3"
                fi
                """);

        AiProviderService service = new AiProviderService(
                new AiCliRunner(),
                new ObjectMapper(),
                codex.toString(),
                kimi.toString()
        );

        AiProviderListDto status = service.describe(true);

        assertThat(status.getProviders()).hasSize(2);
        AiProviderDto detected = status.getProviders().getFirst();
        assertThat(detected.getId()).isEqualTo("codex");
        assertThat(detected.isInstalled()).isTrue();
        assertThat(detected.getAuthenticated()).isFalse();
        assertThat(detected.getState()).isEqualTo("needs-sign-in");
        assertThat(detected.getVersion()).isEqualTo("0.173.0");
        assertThat(detected.getModels()).hasSizeGreaterThan(4);
        assertThat(detected.getModels().getFirst().getId()).isEqualTo("gpt-6.2-sol");
    }

    @Test
    void extractsDevicePromptFromTheLoginProcessAndAllowsCancellation() throws Exception {
        Path codex = executable("fake-codex-login", """
                #!/bin/sh
                case "$1" in
                  --version) echo "codex-cli 0.173.0";;
                  login)
                    if [ "$2" = "status" ]; then
                      echo "Not logged in"
                      exit 1
                    fi
                    echo "Open https://auth.openai.com/codex/device"
                    echo "code: ABCD-EFGH"
                    sleep 6
                    ;;
                  app-server) exit 1;;
                esac
                """);
        AiProviderService service = new AiProviderService(
                new AiCliRunner(),
                new ObjectMapper(),
                codex.toString(),
                temp.resolve("missing-kimi").toString()
        );

        AiAuthDto started = service.startAuth("codex");
        assertThat(started.getPhase()).isEqualTo("waiting");
        assertThat(started.getFlowId()).isNotBlank();

        Thread.sleep(300);
        AiAuthDto waiting = service.authStatus("codex", started.getFlowId());
        assertThat(waiting.getVerificationUrl()).isEqualTo("https://auth.openai.com/codex/device");
        assertThat(waiting.getUserCode()).isEqualTo("ABCD-EFGH");

        AiAuthDto cancelled = service.cancelAuth("codex", started.getFlowId());
        assertThat(cancelled.getPhase()).isEqualTo("cancelled");
    }

    private Path executable(String name, String source) throws Exception {
        Path file = temp.resolve(name);
        Files.writeString(file, source, StandardCharsets.UTF_8);
        Files.setPosixFilePermissions(file, Set.of(
                PosixFilePermission.OWNER_READ,
                PosixFilePermission.OWNER_WRITE,
                PosixFilePermission.OWNER_EXECUTE
        ));
        return file;
    }
}
