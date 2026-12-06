package com.openbot.chat.workspace;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.openbot.bot.service.BotService;
import com.openbot.chat.domain.ChatException;
import com.openbot.chat.domain.ChatThreadRecord;
import com.openbot.chat.repository.ChatRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class WorkspaceService {

    private static final int MAX_ENTRIES = 500;
    private static final int MAX_FILE_BYTES = 256 * 1024;

    private final BotService bots;
    private final ChatRepository chats;
    private final Path workspaceRoot;

    public WorkspaceService(
            BotService bots,
            ChatRepository chats,
            @Value("${openbot.workspace-root:${user.home}/.openbot/workspaces}") String workspaceRoot
    ) {
        this.bots = bots;
        this.chats = chats;
        this.workspaceRoot = Path.of(workspaceRoot).toAbsolutePath().normalize();
    }

    public WorkspaceDirectoryVo list(String botId, String threadId, String rawPath) {
        Path root = root(botId, threadId);
        Path directory = resolve(root, rawPath);
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw new ChatException(ChatException.Reason.NOT_FOUND, "工作目录不存在");
        }
        try (java.util.stream.Stream<Path> stream = Files.list(directory)) {
            List<WorkspaceEntryVo> entries = new ArrayList<>();
            for (Path child : stream.sorted(Comparator.comparing(Path::getFileName)).toList()) {
                Path safe = safeChild(root, child);
                if (safe == null) {
                    continue;
                }
                boolean isDirectory = Files.isDirectory(safe, LinkOption.NOFOLLOW_LINKS);
                long size = isDirectory ? 0 : Files.size(safe);
                long modifiedAt = Files.getLastModifiedTime(safe, LinkOption.NOFOLLOW_LINKS).toMillis();
                entries.add(new WorkspaceEntryVo(
                        safe.getFileName().toString(),
                        portable(root.relativize(safe)),
                        isDirectory,
                        size,
                        modifiedAt
                ));
                if (entries.size() >= MAX_ENTRIES) {
                    break;
                }
            }
            entries.sort(Comparator
                    .comparing(WorkspaceEntryVo::isDirectory).reversed()
                    .thenComparing(WorkspaceEntryVo::getName, String.CASE_INSENSITIVE_ORDER));
            return new WorkspaceDirectoryVo(portable(root.relativize(directory)), entries);
        } catch (IOException exception) {
            throw failure("无法读取工作目录");
        }
    }

    public WorkspaceFileVo file(String botId, String threadId, String rawPath) {
        Path root = root(botId, threadId);
        Path file = resolve(root, rawPath);
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new ChatException(ChatException.Reason.NOT_FOUND, "文件不存在");
        }
        try {
            long size = Files.size(file);
            byte[] bytes;
            try (InputStream input = Files.newInputStream(file)) {
                bytes = input.readNBytes(MAX_FILE_BYTES + 1);
            }
            int limit = Math.min(bytes.length, MAX_FILE_BYTES);
            boolean binary = false;
            for (int index = 0; index < limit; index++) {
                if (bytes[index] == 0) {
                    binary = true;
                    break;
                }
            }
            return new WorkspaceFileVo(
                    portable(root.relativize(file)),
                    binary ? "" : new String(bytes, 0, limit, StandardCharsets.UTF_8),
                    binary,
                    size > MAX_FILE_BYTES,
                    size
            );
        } catch (IOException exception) {
            throw failure("无法读取文件");
        }
    }

    private Path root(String botId, String threadId) {
        bots.get(botId);
        ChatThreadRecord thread = chats.findThread(botId, threadId)
                .orElseThrow(() -> new ChatException(ChatException.Reason.NOT_FOUND, "对话不存在"));
        Path root = thread.getWorkspacePath() == null || thread.getWorkspacePath().isBlank()
                ? workspaceRoot.resolve(botId)
                : Path.of(thread.getWorkspacePath());
        try {
            Files.createDirectories(root);
            return root.toRealPath();
        } catch (IOException exception) {
            throw failure("无法访问工作目录");
        }
    }

    private Path resolve(Path root, String rawPath) {
        try {
            String value = rawPath == null ? "" : rawPath.trim();
            Path relative = value.isEmpty() ? Path.of("") : Path.of(value);
            if (relative.isAbsolute()) {
                throw new ChatException(ChatException.Reason.BAD_REQUEST, "工作区路径必须相对当前目录");
            }
            Path target = root.resolve(relative).normalize();
            if (!target.startsWith(root)) {
                throw new ChatException(ChatException.Reason.BAD_REQUEST, "工作区路径越界");
            }
            if (!Files.exists(target)) {
                throw new ChatException(ChatException.Reason.NOT_FOUND, "工作区路径不存在");
            }
            Path real = target.toRealPath();
            if (!real.startsWith(root)) {
                throw new ChatException(ChatException.Reason.BAD_REQUEST, "工作区路径越界");
            }
            return real;
        } catch (InvalidPathException exception) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "工作区路径无效");
        } catch (IOException exception) {
            throw failure("无法访问工作区路径");
        }
    }

    private Path safeChild(Path root, Path child) {
        try {
            if (Files.isSymbolicLink(child)) {
                Path real = child.toRealPath();
                return real.startsWith(root) ? real : null;
            }
            return child;
        } catch (IOException exception) {
            return null;
        }
    }

    private static String portable(Path path) {
        return path.toString().replace('\\', '/');
    }

    private static ChatException failure(String message) {
        return new ChatException(ChatException.Reason.INTERNAL, message);
    }
}
