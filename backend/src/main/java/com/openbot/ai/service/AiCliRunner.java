package com.openbot.ai.service;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.stereotype.Component;

@Component
public class AiCliRunner {

    private static final int MAX_OUTPUT_CHARS = 64_000;

    public CommandResult run(List<String> command, Duration timeout) {
        return run(new ProcessBuilder(command).redirectErrorStream(true), timeout);
    }

    public CommandResult runJson(List<String> command, Path directory, Duration timeout) {
        ProcessBuilder builder = new ProcessBuilder(command)
                .directory(directory.toFile())
                .redirectError(ProcessBuilder.Redirect.DISCARD);
        return run(builder, timeout);
    }

    private CommandResult run(ProcessBuilder builder, Duration timeout) {
        Process process;
        try {
            process = builder.start();
        } catch (IOException exception) {
            return new CommandResult(false, -1, "", false);
        }

        StringBuilder output = new StringBuilder();
        Thread reader = Thread.ofVirtual().start(() -> {
            try (InputStreamReader input = new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8)) {
                char[] buffer = new char[2048];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    if (output.length() < MAX_OUTPUT_CHARS) {
                        output.append(buffer, 0, Math.min(read, MAX_OUTPUT_CHARS - output.length()));
                    }
                }
            } catch (IOException ignored) {
                // The exit code still tells whether the command completed.
            }
        });

        boolean finished = false;
        try {
            finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        } finally {
            if (!finished) {
                stop(process);
            }
        }
        try {
            reader.join(1_000);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }

        return new CommandResult(true, finished ? process.exitValue() : -1, output.toString(), !finished);
    }

    public void stop(Process process) {
        try {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
        } catch (RuntimeException ignored) {
            // Process-tree inspection is unavailable in some sandboxes; the child itself can still be stopped.
        }
        try {
            process.destroyForcibly();
        } catch (RuntimeException ignored) {
            // A process that already exited needs no further cleanup.
        }
    }

    @Getter
    @AllArgsConstructor
    public static final class CommandResult {

        private final boolean started;
        private final int exitCode;
        private final String output;
        private final boolean timedOut;
    }
}
