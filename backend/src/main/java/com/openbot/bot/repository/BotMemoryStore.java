package com.openbot.bot.repository;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.openbot.bot.domain.BotMemory;
import com.openbot.chat.domain.ChatException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

@Repository
public class BotMemoryStore {

    private static final int MAX_BYTES = 24 * 1024;
    private static final int MAX_READ_BYTES = 256 * 1024;
    private static final int MAX_LINES = 200;
    private static final int NOTE_MAX_CHARS = 1000;
    private static final int NOTE_MAX_LINES = 20;
    private static final String NOTES = "MEMORY.md";
    private static final String DISABLED = "disabled";
    private static final String REDACTED = "[已隐藏凭据]";
    private static final Pattern PRIVATE_KEY = Pattern.compile(
            "(?s)-----BEGIN [^\n-]*PRIVATE KEY-----.*?-----END [^\n-]*PRIVATE KEY-----");
    private static final Pattern SECRET_TOKEN = Pattern.compile(
            "(?i)\\b(?:sk-[a-z0-9_-]{12,}|gh[pousr]_[a-z0-9]{12,}|github_pat_[a-z0-9_]{12,}|bearer[ \\t]+[a-z0-9._~+/=-]{12,})");
    private static final Pattern SECRET_VALUE = Pattern.compile(
            "(?im)(\\b(?:api[ _-]?key|access[ _-]?token|refresh[ _-]?token|client[ _-]?secret|password|token)"
                    + "|密码|口令|密钥)([ \\t]*[:：=][ \\t]*)([^\\r\\n]+)");

    private final Path root;

    public BotMemoryStore(@Value("${openbot.memory-root:${user.home}/.openbot/memory}") String root) {
        this.root = Path.of(root).toAbsolutePath().normalize();
    }

    public synchronized BotMemory get(String botId) {
        try {
            return read(directory(botId));
        } catch (IOException exception) {
            throw storageFailure();
        }
    }

    public synchronized BotMemory forTurn(String botId) {
        if (Files.exists(directory(botId).resolve(DISABLED), LinkOption.NOFOLLOW_LINKS)) {
            return snapshot(false, "", new byte[0]);
        }
        return get(botId);
    }

    public synchronized BotMemory replace(String botId, String text, String expectedRevision) {
        Path directory = directory(botId);
        try {
            BotMemory current = read(directory);
            if (!current.getRevision().equals(expectedRevision)) {
                throw new ChatException(ChatException.Reason.CONFLICT, "记忆已更新，请重新加载后再保存。");
            }
            return save(directory, text, current.isEnabled());
        } catch (IOException exception) {
            throw storageFailure();
        }
    }

    public synchronized BotMemory setEnabled(String botId, boolean enabled) {
        Path directory = directory(botId);
        try {
            BotMemory current = read(directory);
            if (enabled) {
                Files.deleteIfExists(directory.resolve(DISABLED));
            } else if (current.isEnabled()) {
                write(directory.resolve(DISABLED), new byte[0]);
            }
            return new BotMemory(enabled, current.getText(), current.getRevision(), MAX_BYTES, MAX_LINES);
        } catch (IOException exception) {
            throw storageFailure();
        }
    }

    public synchronized void remember(String botId, String note) {
        Path directory = directory(botId);
        String normalized = redact(normalize(note)).strip();
        if (normalized.isEmpty() || normalized.length() > NOTE_MAX_CHARS
                || normalized.lines().count() > NOTE_MAX_LINES) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "记忆条目须为 1 至 1000 个字符，最多 20 行。");
        }
        try {
            BotMemory current = read(directory);
            if (!current.isEnabled()) {
                throw new ChatException(ChatException.Reason.CONFLICT, "这个 Bot 的记忆已关闭。");
            }
            String entry = "- " + normalized.replace("\n", "\n  ");
            String previous = current.getText().stripTrailing();
            if (!("\n" + previous + "\n").contains("\n" + entry + "\n")) {
                save(directory, (previous.isEmpty() ? "" : previous + "\n\n") + entry + "\n", true);
            }
        } catch (IOException exception) {
            throw storageFailure();
        }
    }

    public static String forPrompt(BotMemory notes) {
        String text = notes.getText().lines().limit(MAX_LINES).collect(Collectors.joining("\n"));
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= MAX_BYTES) {
            return text;
        }
        int end = MAX_BYTES;
        while ((bytes[end] & 0xc0) == 0x80) {
            end--;
        }
        return new String(bytes, 0, end, StandardCharsets.UTF_8);
    }

    public synchronized void delete(String botId) {
        Path directory = directory(botId);
        try {
            Files.deleteIfExists(directory.resolve(NOTES));
            Files.deleteIfExists(directory.resolve(DISABLED));
        } catch (IOException exception) {
            throw storageFailure();
        }
    }

    private BotMemory save(Path directory, String text, boolean enabled) throws IOException {
        String normalized = redact(normalize(text));
        byte[] bytes = normalized.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES || normalized.lines().count() > MAX_LINES) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "记忆最多 24 KB、200 行，请精简后保存。");
        }
        Path notes = directory.resolve(NOTES);
        if (normalized.isBlank()) {
            Files.deleteIfExists(notes);
            return snapshot(enabled, "", new byte[0]);
        }
        write(notes, bytes);
        return snapshot(enabled, normalized, bytes);
    }

    private BotMemory read(Path directory) throws IOException {
        Path notes = directory.resolve(NOTES);
        byte[] bytes = new byte[0];
        if (Files.exists(notes, LinkOption.NOFOLLOW_LINKS)) {
            try (InputStream input = Files.newInputStream(notes, LinkOption.NOFOLLOW_LINKS)) {
                bytes = input.readNBytes(MAX_READ_BYTES + 1);
            }
            if (bytes.length > MAX_READ_BYTES) {
                throw new ChatException(ChatException.Reason.BAD_REQUEST, "MEMORY.md 超过 256 KB，请在文件中精简记忆。");
            }
        }
        String text = redact(normalize(new String(bytes, StandardCharsets.UTF_8)));
        return snapshot(!Files.exists(directory.resolve(DISABLED), LinkOption.NOFOLLOW_LINKS), text, bytes);
    }

    private static void write(Path target, byte[] content) throws IOException {
        Path parent = target.getParent();
        Files.createDirectories(parent);
        Path staged = parent.getFileSystem().supportedFileAttributeViews().contains("posix")
                ? Files.createTempFile(parent, ".memory-", ".tmp", PosixFilePermissions.asFileAttribute(
                        PosixFilePermissions.fromString("rw-------")))
                : Files.createTempFile(parent, ".memory-", ".tmp");
        try {
            Files.write(staged, content);
            Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(staged);
        }
    }

    private static BotMemory snapshot(boolean enabled, String text, byte[] bytes) {
        return new BotMemory(enabled, text, HexFormat.of().formatHex(digest(bytes)), MAX_BYTES, MAX_LINES);
    }

    private static byte[] digest(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private Path directory(String botId) {
        if (!botId.matches("[a-zA-Z0-9_-]{1,128}")) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "Bot ID 无效。");
        }
        Path directory = root.resolve(botId);
        if (Files.isSymbolicLink(directory)) {
            throw storageFailure();
        }
        return directory;
    }

    private static String normalize(String text) {
        return text.replace("\r\n", "\n").replace('\r', '\n');
    }

    private static String redact(String text) {
        String keys = PRIVATE_KEY.matcher(text).replaceAll(REDACTED);
        String values = SECRET_VALUE.matcher(keys).replaceAll("$1$2" + REDACTED);
        return SECRET_TOKEN.matcher(values).replaceAll(REDACTED);
    }

    private static ChatException storageFailure() {
        return new ChatException(ChatException.Reason.INTERNAL, "无法访问 Bot 记忆文件。");
    }
}
