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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.bot.domain.BotMemory;
import com.openbot.bot.domain.MemoryJournalEntry;
import com.openbot.bot.domain.MemoryTopic;
import com.openbot.bot.domain.MemoryTopicSummary;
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
    private static final int TOPIC_MAX_BYTES = 64 * 1024;
    private static final int MAX_TOPICS = 40;
    private static final int JOURNAL_LIMIT = 50;
    private static final String NOTES = "MEMORY.md";
    private static final String DISABLED = "disabled";
    private static final String CAPTURE_DISABLED = "capture-disabled";
    private static final String TOPICS = "topics";
    private static final String JOURNAL = "journal.json";
    private static final String REDACTED = "[已隐藏凭据]";
    private static final Pattern TOPIC_NAME = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");
    private static final Pattern PRIVATE_KEY = Pattern.compile(
            "(?s)-----BEGIN [^\n-]*PRIVATE KEY-----.*?-----END [^\n-]*PRIVATE KEY-----");
    private static final Pattern SECRET_TOKEN = Pattern.compile(
            "(?i)\\b(?:sk-[a-z0-9_-]{12,}|gh[pousr]_[a-z0-9]{12,}|github_pat_[a-z0-9_]{12,}|bearer[ \\t]+[a-z0-9._~+/=-]{12,})");
    private static final Pattern SECRET_VALUE = Pattern.compile(
            "(?im)(\\b(?:api[ _-]?key|access[ _-]?token|refresh[ _-]?token|client[ _-]?secret|password|token)"
                    + "|密码|口令|密钥)([ \\t]*[:：=][ \\t]*)([^\\r\\n]+)");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<MemoryJournalEntry>> JOURNAL_TYPE = new TypeReference<>() {
    };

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
        Path directory = directory(botId);
        if (Files.exists(directory.resolve(DISABLED), LinkOption.NOFOLLOW_LINKS)) {
            return snapshot(directory, false, "", new byte[0], List.of());
        }
        try {
            return read(directory);
        } catch (IOException exception) {
            throw storageFailure();
        }
    }

    public synchronized BotMemory replace(String botId, String text, String expectedRevision) {
        Path directory = directory(botId);
        try {
            BotMemory current = read(directory);
            if (!current.getRevision().equals(expectedRevision)) {
                throw new ChatException(ChatException.Reason.CONFLICT, "记忆已更新，请重新加载后再保存。");
            }
            return writeMain(directory, text, current.isEnabled(), "person", "ui");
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
            return new BotMemory(
                    enabled,
                    current.isAutoCapture(),
                    current.getText(),
                    current.getRevision(),
                    current.getMaxBytes(),
                    current.getMaxLines(),
                    current.getTopics()
            );
        } catch (IOException exception) {
            throw storageFailure();
        }
    }

    public synchronized BotMemory setAutoCapture(String botId, boolean enabled) {
        Path directory = directory(botId);
        try {
            BotMemory current = read(directory);
            if (enabled) {
                Files.deleteIfExists(directory.resolve(CAPTURE_DISABLED));
            } else {
                write(directory.resolve(CAPTURE_DISABLED), new byte[0]);
            }
            return new BotMemory(
                    current.isEnabled(),
                    enabled,
                    current.getText(),
                    current.getRevision(),
                    current.getMaxBytes(),
                    current.getMaxLines(),
                    current.getTopics()
            );
        } catch (IOException exception) {
            throw storageFailure();
        }
    }

    public synchronized void remember(String botId, String note) {
        append(botId, note, "bot", "memory_update");
    }

    public synchronized void append(String botId, String note, String actor, String via) {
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
                writeMain(
                        directory,
                        (previous.isEmpty() ? "" : previous + "\n\n") + entry + "\n",
                        true,
                        actor,
                        via
                );
            }
        } catch (IOException exception) {
            throw storageFailure();
        }
    }

    public synchronized void replaceText(String botId, String oldText, String newText) {
        Path directory = directory(botId);
        String target = oldText == null ? "" : oldText.strip();
        if (target.isEmpty()) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "请提供要修改的原文。");
        }
        try {
            BotMemory current = read(directory);
            int count = occurrences(current.getText(), target);
            if (count == 0) {
                throw new ChatException(ChatException.Reason.NOT_FOUND, "没有找到要修改的记忆。");
            }
            if (count > 1) {
                throw new ChatException(ChatException.Reason.CONFLICT, "原文出现多次，请提供更精确的片段。");
            }
            String replacement = redact(normalize(newText == null ? "" : newText)).strip();
            String updated = current.getText().replace(target, replacement).stripTrailing();
            writeMain(directory, updated.isEmpty() ? "" : updated + "\n", current.isEnabled(), "bot", "memory_update");
        } catch (IOException exception) {
            throw storageFailure();
        }
    }

    public synchronized void forget(String botId, String text) {
        Path directory = directory(botId);
        String target = text == null ? "" : text.strip();
        if (target.isEmpty()) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "请提供要忘记的内容。");
        }
        try {
            BotMemory current = read(directory);
            List<String> kept = current.getText().lines()
                    .filter(line -> !line.contains(target))
                    .toList();
            String updated = String.join("\n", kept).stripTrailing();
            if (updated.equals(current.getText().stripTrailing())) {
                throw new ChatException(ChatException.Reason.NOT_FOUND, "没有找到要忘记的记忆。");
            }
            writeMain(directory, updated.isEmpty() ? "" : updated + "\n", current.isEnabled(), "bot", "memory_update");
            for (MemoryTopicSummary topic : current.getTopics()) {
                MemoryTopic full = readTopic(directory, topic.getName());
                if (full.getText().contains(target)) {
                    writeTopic(
                            botId,
                            topic.getName(),
                            topic.getTitle(),
                            full.getText().lines().filter(line -> !line.contains(target))
                                    .collect(Collectors.joining("\n")),
                            "bot",
                            topic.getRevision()
                    );
                }
            }
        } catch (IOException exception) {
            throw storageFailure();
        }
    }

    public synchronized MemoryTopic topic(String botId, String name) {
        try {
            return readTopic(directory(botId), topicName(name));
        } catch (IOException exception) {
            throw storageFailure();
        }
    }

    public synchronized MemoryTopic writeTopic(
            String botId,
            String name,
            String title,
            String text,
            String actor,
            String expectedRevision
    ) {
        Path directory = directory(botId);
        String slug = topicName(name);
        String cleanTitle = redact(normalize(title == null ? "" : title)).replaceAll("[\\r\\n]+", " ").strip();
        if (cleanTitle.isBlank()) {
            cleanTitle = slug;
        }
        String body = redact(normalize(text == null ? "" : text)).strip();
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > TOPIC_MAX_BYTES) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "主题记忆不能超过 64 KB。");
        }
        try {
            Path topicDirectory = directory.resolve(TOPICS);
            if (Files.isSymbolicLink(topicDirectory)) {
                throw storageFailure();
            }
            List<MemoryTopicSummary> topics = topicSummaries(directory);
            MemoryTopic existing = Files.exists(topicFile(directory, slug), LinkOption.NOFOLLOW_LINKS)
                    ? readTopic(directory, slug)
                    : null;
            if (expectedRevision != null && (existing == null || !expectedRevision.equals(existing.getRevision()))) {
                throw new ChatException(ChatException.Reason.CONFLICT, "主题记忆已更新，请重新加载后再保存。");
            }
            if (existing == null && topics.size() >= MAX_TOPICS) {
                throw new ChatException(ChatException.Reason.BAD_REQUEST, "每个 Bot 最多保存 40 个记忆主题。");
            }
            String previous = existing == null ? null : topicMarkdown(existing);
            String content = "# " + cleanTitle + "\n\n" + body + (body.endsWith("\n") ? "" : "\n");
            write(topicFile(directory, slug), content.getBytes(StandardCharsets.UTF_8));
            journal(directory, "topics/" + slug + ".md", existing == null ? "created" : "edited",
                    actor, previous, content);
            return readTopic(directory, slug);
        } catch (IOException exception) {
            throw storageFailure();
        }
    }

    public synchronized void deleteTopic(String botId, String name, String actor) {
        Path directory = directory(botId);
        String slug = topicName(name);
        try {
            MemoryTopic existing = readTopic(directory, slug);
            Files.deleteIfExists(topicFile(directory, slug));
            journal(directory, "topics/" + slug + ".md", "deleted", actor, topicMarkdown(existing), null);
        } catch (IOException exception) {
            throw storageFailure();
        }
    }

    public synchronized List<MemoryTopicSummary> topics(String botId) {
        try {
            return topicSummaries(directory(botId));
        } catch (IOException exception) {
            throw storageFailure();
        }
    }

    public synchronized List<MemoryJournalEntry> journal(String botId) {
        try {
            return readJournal(directory(botId));
        } catch (IOException exception) {
            throw storageFailure();
        }
    }

    public synchronized BotMemory revert(String botId, String entryId) {
        Path directory = directory(botId);
        try {
            List<MemoryJournalEntry> entries = readJournal(directory);
            MemoryJournalEntry target = entries.stream()
                    .filter(entry -> entry.getId().equals(entryId))
                    .findFirst()
                    .orElseThrow(() -> new ChatException(ChatException.Reason.NOT_FOUND, "记忆变更不存在"));
            String current;
            if (NOTES.equals(target.getPath())) {
                BotMemory currentMemory = read(directory);
                current = currentMemory.getText();
                writeMain(
                        directory,
                        target.getBefore() == null ? "" : target.getBefore(),
                        currentMemory.isEnabled(),
                        "person",
                        "revert"
                );
            } else if (target.getPath().startsWith("topics/")) {
                String name = target.getPath().substring("topics/".length(), target.getPath().length() - 3);
                Path targetFile = topicFile(directory, topicName(name));
                current = Files.exists(targetFile) ? Files.readString(targetFile) : "";
                if (target.getBefore() == null) {
                    Files.deleteIfExists(targetFile);
                } else {
                    write(targetFile, target.getBefore().getBytes(StandardCharsets.UTF_8));
                }
                journal(directory, target.getPath(), "reverted", "person",
                        current, target.getBefore());
            } else {
                throw new ChatException(ChatException.Reason.BAD_REQUEST, "这个记忆变更无法恢复");
            }
            return read(directory);
        } catch (IOException exception) {
            throw storageFailure();
        }
    }

    public static String forPrompt(BotMemory notes) {
        if (!notes.isEnabled()) {
            return "";
        }
        String text = notes.getText().lines().limit(MAX_LINES).collect(Collectors.joining("\n"));
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) {
            int end = MAX_BYTES;
            while ((bytes[end] & 0xc0) == 0x80) {
                end--;
            }
            text = new String(bytes, 0, end, StandardCharsets.UTF_8);
        }
        if (notes.getTopics().isEmpty()) {
            return text;
        }
        StringBuilder prompt = new StringBuilder(text);
        prompt.append(text.isBlank() ? "" : "\n\n")
                .append("Memory topics available through memory_update action topic_read:\n");
        for (MemoryTopicSummary topic : notes.getTopics().stream().limit(MAX_TOPICS).toList()) {
            prompt.append("- ").append(topic.getName())
                    .append(": ").append(topic.getTitle());
            if (!topic.getDescription().isBlank()) {
                prompt.append(" — ").append(topic.getDescription());
            }
            prompt.append('\n');
        }
        return prompt.toString();
    }

    public synchronized void delete(String botId) {
        Path directory = directory(botId);
        try {
            Files.deleteIfExists(directory.resolve(NOTES));
            Files.deleteIfExists(directory.resolve(DISABLED));
            Files.deleteIfExists(directory.resolve(CAPTURE_DISABLED));
            Files.deleteIfExists(directory.resolve(JOURNAL));
            deleteTree(directory.resolve(TOPICS));
        } catch (IOException exception) {
            throw storageFailure();
        }
    }

    private BotMemory writeMain(
            Path directory,
            String text,
            boolean enabled,
            String actor,
            String via
    ) throws IOException {
        BotMemory current = read(directory);
        String normalized = redact(normalize(text));
        byte[] bytes = normalized.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES || normalized.lines().count() > MAX_LINES) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "记忆最多 24 KB、200 行，请精简后保存。");
        }
        Path notes = directory.resolve(NOTES);
        if (normalized.isBlank()) {
            Files.deleteIfExists(notes);
        } else {
            write(notes, bytes);
        }
        if (!current.getText().equals(normalized)) {
            journal(directory, NOTES, current.getText().isEmpty() ? "created" : "edited",
                    actor, current.getText(), normalized);
        }
        return snapshot(directory, enabled, normalized, bytes, topicSummaries(directory));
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
        return snapshot(
                directory,
                !Files.exists(directory.resolve(DISABLED), LinkOption.NOFOLLOW_LINKS),
                text,
                bytes,
                topicSummaries(directory)
        );
    }

    private List<MemoryTopicSummary> topicSummaries(Path directory) throws IOException {
        Path topics = directory.resolve(TOPICS);
        if (!Files.isDirectory(topics, LinkOption.NOFOLLOW_LINKS)) {
            return List.of();
        }
        try (java.util.stream.Stream<Path> stream = Files.list(topics)) {
            List<MemoryTopicSummary> summaries = new ArrayList<>();
            for (Path file : stream
                    .filter(path -> path.getFileName().toString().endsWith(".md"))
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .toList()) {
                String name = file.getFileName().toString().replaceFirst("\\.md$", "");
                if (!TOPIC_NAME.matcher(name).matches() || Files.isSymbolicLink(file)) {
                    continue;
                }
                MemoryTopic topic = readTopic(directory, name);
                summaries.add(new MemoryTopicSummary(
                        topic.getName(),
                        topic.getTitle(),
                        topic.getDescription(),
                        topic.getRevision(),
                        topic.getUpdatedAt()
                ));
            }
            return List.copyOf(summaries);
        }
    }

    private MemoryTopic readTopic(Path directory, String name) throws IOException {
        Path file = topicFile(directory, name);
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new ChatException(ChatException.Reason.NOT_FOUND, "记忆主题不存在");
        }
        byte[] bytes = Files.readAllBytes(file);
        String content = new String(bytes, StandardCharsets.UTF_8);
        String title = name;
        List<String> bodyLines = new ArrayList<>();
        for (String line : normalize(content).lines().toList()) {
            if (title.equals(name) && line.startsWith("# ")) {
                title = line.substring(2).strip();
            } else {
                bodyLines.add(line);
            }
        }
        String body = String.join("\n", bodyLines).strip();
        String description = body.lines()
                .map(String::strip)
                .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                .findFirst()
                .orElse("");
        if (description.length() > 160) {
            description = description.substring(0, 159) + "…";
        }
        return new MemoryTopic(
                name,
                title,
                description,
                body,
                HexFormat.of().formatHex(digest(bytes)),
                Files.getLastModifiedTime(file, LinkOption.NOFOLLOW_LINKS).toMillis()
        );
    }

    private String topicMarkdown(MemoryTopic topic) {
        return "# " + topic.getTitle() + "\n\n" + topic.getText() + (topic.getText().endsWith("\n") ? "" : "\n");
    }

    private void journal(Path directory, String path, String action, String actor, String before, String after)
            throws IOException {
        List<MemoryJournalEntry> entries = readJournal(directory);
        entries.add(new MemoryJournalEntry(
                UUID.randomUUID().toString(),
                path,
                action,
                actor,
                before,
                after,
                System.currentTimeMillis()
        ));
        if (entries.size() > JOURNAL_LIMIT) {
            entries = new ArrayList<>(entries.subList(entries.size() - JOURNAL_LIMIT, entries.size()));
        }
        write(directory.resolve(JOURNAL), JSON.writeValueAsBytes(entries));
    }

    private List<MemoryJournalEntry> readJournal(Path directory) throws IOException {
        Path file = directory.resolve(JOURNAL);
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            return new ArrayList<>();
        }
        byte[] bytes = Files.readAllBytes(file);
        if (bytes.length == 0) {
            return new ArrayList<>();
        }
        try {
            return new ArrayList<>(JSON.readValue(bytes, JOURNAL_TYPE));
        } catch (IOException exception) {
            return new ArrayList<>();
        }
    }

    private static BotMemory snapshot(
            Path directory,
            boolean enabled,
            String text,
            byte[] bytes,
            List<MemoryTopicSummary> topics
    ) {
        return new BotMemory(
                enabled,
                !Files.exists(directory.resolve(CAPTURE_DISABLED), LinkOption.NOFOLLOW_LINKS),
                text,
                HexFormat.of().formatHex(digest(bytes)),
                MAX_BYTES,
                MAX_LINES,
                topics == null ? List.of() : topics
        );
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

    private Path topicFile(Path directory, String name) {
        return directory.resolve(TOPICS).resolve(name + ".md");
    }

    private static String topicName(String name) {
        String value = name == null ? "" : name.strip();
        if (!TOPIC_NAME.matcher(value).matches()) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST,
                    "主题名称只能使用小写字母、数字和连字符。");
        }
        return value;
    }

    private static int occurrences(String text, String target) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(target, index)) >= 0) {
            count++;
            index += target.length();
        }
        return count;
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

    private static void deleteTree(Path directory) throws IOException {
        if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (java.util.stream.Stream<Path> stream = Files.walk(directory)) {
            for (Path path : stream.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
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
