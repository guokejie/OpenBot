package com.openbot.bot.memory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.openbot.ai.service.AiCliRunner;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class CodexMemoryExtractionClient implements MemoryExtractionClient {

    private static final Duration TIMEOUT = Duration.ofSeconds(60);

    private final AiCliRunner runner;
    private final String codexCli;

    public CodexMemoryExtractionClient(
            AiCliRunner runner,
            @Value("${openbot.ai.codex-cli:codex}") String codexCli
    ) {
        this.runner = runner;
        this.codexCli = codexCli;
    }

    @Override
    public String extract(String model, String prompt) {
        Path directory = null;
        try {
            directory = Files.createTempDirectory("openbot-memory-capture-");
            Path output = directory.resolve("last-message.txt");
            List<String> command = new ArrayList<>(List.of(
                    codexCli,
                    "exec",
                    "--ephemeral",
                    "--ignore-user-config",
                    "--ignore-rules",
                    "--skip-git-repo-check",
                    "--sandbox",
                    "read-only",
                    "--color",
                    "never",
                    "-C",
                    directory.toString(),
                    "-o",
                    output.toString(),
                    "-c",
                    "features.shell_tool=false",
                    "-c",
                    "features.unified_exec=false"
            ));
            if (model != null && !model.isBlank()) {
                command.add("-m");
                command.add(model);
            }
            command.add(prompt);
            AiCliRunner.CommandResult result = runner.run(command, TIMEOUT);
            if (!result.isStarted() || result.getExitCode() != 0 || result.isTimedOut()) {
                log.debug("Memory capture model call failed: {}", result.getOutput());
                return null;
            }
            if (Files.isRegularFile(output)) {
                return Files.readString(output, StandardCharsets.UTF_8);
            }
            return result.getOutput();
        } catch (IOException exception) {
            log.debug("Memory capture model call failed", exception);
            return null;
        } finally {
            deleteTree(directory);
        }
    }

    private static void deleteTree(Path directory) {
        if (directory == null) {
            return;
        }
        try (java.util.stream.Stream<Path> stream = Files.walk(directory)) {
            for (Path path : stream.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException ignored) {
        }
    }
}
