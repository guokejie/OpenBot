package com.openbot.chat.runtime;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class CodexWorkspacePolicy {

    static final Map<String, Object> APPROVAL_POLICY = Map.of("granular", Map.of(
            "sandbox_approval", false,
            "rules", false,
            "request_permissions", false,
            "skill_approval", false,
            "mcp_elicitations", true
    ));

    private final Path workspaceRoot;
    private final Path codexHome;
    private final Set<Path> protectedPaths = new LinkedHashSet<>();

    public CodexWorkspacePolicy(
            @Value("${openbot.workspace-root:${user.home}/.openbot/workspaces}") String workspaceRoot,
            @Value("${openbot.memory-root:${user.home}/.openbot/memory}") String memoryRoot,
            @Value("${openbot.database-file:${user.home}/.openbot/openbot.db}") String database
    ) {
        this.workspaceRoot = absolute(workspaceRoot);
        protect(absolute(memoryRoot));
        protect(absolute(database));
        for (String suffix : List.of("-wal", "-shm", "-journal")) {
            protect(absolute(database + suffix));
        }
        Path defaultHome = Path.of(System.getProperty("user.home"), ".codex");
        String configuredHome = System.getenv("CODEX_HOME");
        codexHome = configuredHome == null || configuredHome.isBlank() ? defaultHome : absolute(configuredHome);
        protect(defaultHome);
        protect(codexHome);
        protectEnvironmentPath("CODEX_SQLITE_HOME");
    }

    List<String> arguments(String profile, String botId, Path workspace) {
        Path work = workspace.toAbsolutePath().normalize();
        Path realWork = resolved(work);
        Path realRoot = resolved(workspaceRoot);
        Path ownWorkspace = realRoot.resolve(botId);
        boolean managed = work.startsWith(workspaceRoot) || realWork.startsWith(realRoot);
        if ((managed && !realWork.startsWith(ownWorkspace))
                || protectedPaths.stream().anyMatch(realWork::startsWith)) {
            throw new IllegalStateException("这个 Bot 不能在其他 Bot 的工作区或 OpenBot 私有存储中运行。");
        }

        Set<Path> blocked = new LinkedHashSet<>(protectedPaths);
        blocked.add(workspaceRoot);
        blocked.add(realRoot);
        String fileRules = blocked.stream()
                .map(path -> quote(path.toString()) + "=\"deny\"")
                .collect(Collectors.joining(","));
        if (managed) {
            fileRules += "," + quote(ownWorkspace.toString()) + "=\"write\"";
        }
        return List.of(
                "-c", "default_permissions=" + quote(profile),
                "-c", "permissions." + profile + "={extends=\":workspace\",filesystem={" + fileRules
                        + "},network={enabled=false,allow_local_binding=false}}",
                "-c", "features.plugins=false",
                "-c", "features.skill_mcp_dependency_install=false"
        );
    }

    // Codex command allow-rules can bypass its OS sandbox completely.
    boolean hasExternalCommandRules(Path workspace) throws IOException {
        if (hasRules(codexHome.resolve("rules")) || hasRules(Path.of("/etc/codex/rules"))) {
            return true;
        }
        for (Path path = resolved(workspace.toAbsolutePath()); path != null; path = path.getParent()) {
            if (hasRules(path.resolve(".codex/rules"))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasRules(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            return false;
        }
        try (java.nio.file.DirectoryStream<Path> rules = Files.newDirectoryStream(directory, "*.rules")) {
            return rules.iterator().hasNext();
        }
    }

    private void protectEnvironmentPath(String name) {
        String value = System.getenv(name);
        if (value != null && !value.isBlank()) {
            protect(absolute(value));
        }
    }

    private void protect(Path path) {
        protectedPaths.add(path);
        protectedPaths.add(resolved(path));
    }

    private static Path absolute(String value) {
        return Path.of(value).toAbsolutePath().normalize();
    }

    private static Path resolved(Path path) {
        try {
            return path.toRealPath();
        } catch (IOException exception) {
            Path parent = path.getParent();
            return parent == null ? path : resolved(parent).resolve(path.getFileName());
        }
    }

    private static String quote(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t") + "\"";
    }
}
