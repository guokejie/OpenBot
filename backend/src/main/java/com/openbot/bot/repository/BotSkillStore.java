package com.openbot.bot.repository;

import java.io.IOException;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.bot.domain.BotSkill;
import com.openbot.bot.domain.BotSkillSummary;
import com.openbot.chat.domain.ChatException;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

@Repository
public class BotSkillStore {

    private static final int MAX_SKILLS = 100;
    private static final int MAX_SKILL_BYTES = 256 * 1024;
    private static final int PROMPT_MAX_BYTES = 64 * 1024;
    private static final int DESCRIPTION_MAX = 1024;
    private static final Pattern NAME = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");
    private static final Pattern FRONTMATTER = Pattern.compile("^---\\R([\\s\\S]*?)\\R---(?:\\R|$)([\\s\\S]*)$");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<Map<String, SkillMeta>> META_TYPE = new TypeReference<>() {
    };

    private final Path root;

    public BotSkillStore(@Value("${openbot.skill-root:${user.home}/.openbot/skills}") String root) {
        this.root = Path.of(root).toAbsolutePath().normalize();
    }

    public synchronized List<BotSkillSummary> list(String botId) {
        Path directory = directory(botId);
        Map<String, SkillMeta> manifest = manifest(directory);
        maybeDiscover(directory, manifest);
        return manifest.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> readOrNull(directory, entry.getKey(), entry.getValue()))
                .filter(skill -> skill != null)
                .map(this::summary)
                .toList();
    }

    public synchronized BotSkill get(String botId, String name) {
        String skillName = name(name);
        Path directory = directory(botId);
        Map<String, SkillMeta> manifest = manifest(directory);
        SkillMeta meta = manifest.get(skillName);
        if (meta == null) {
            throw new ChatException(ChatException.Reason.NOT_FOUND, "Skill 不存在");
        }
        BotSkill skill = readOrNull(directory, skillName, meta);
        if (skill == null) {
            throw new ChatException(ChatException.Reason.NOT_FOUND, "Skill 不存在");
        }
        return skill;
    }

    public synchronized BotSkill save(
            String botId,
            String name,
            String text,
            boolean enabled,
            String expectedRevision,
            String source
    ) {
        String skillName = name(name);
        ParsedSkill parsed = parse(text);
        if (!skillName.equals(parsed.name)) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST,
                    "Skill 名称必须与 SKILL.md frontmatter 中的 name 一致");
        }
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_SKILL_BYTES) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "SKILL.md 不能超过 256 KB");
        }
        Path directory = directory(botId);
        Map<String, SkillMeta> manifest = manifest(directory);
        maybeDiscover(directory, manifest);
        SkillMeta existingMeta = manifest.get(skillName);
        BotSkill existing = existingMeta == null ? null : readOrNull(directory, skillName, existingMeta);
        if (expectedRevision != null && (existing == null || !expectedRevision.equals(existing.getRevision()))) {
            throw new ChatException(ChatException.Reason.CONFLICT, "Skill 已更新，请重新加载后再保存");
        }
        if (existing == null && manifest.size() >= MAX_SKILLS) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "每个 Bot 最多保存 100 个 Skill");
        }
        if (Files.isSymbolicLink(directory.resolve(skillName))) {
            throw failure("无法访问 Skill 存储");
        }
        long now = System.currentTimeMillis();
        SkillMeta meta = existingMeta == null ? new SkillMeta() : existingMeta;
        if (meta.createdAt == 0) {
            meta.createdAt = now;
        }
        meta.enabled = enabled;
        meta.updatedAt = now;
        meta.source = source == null || source.isBlank()
                ? (existing == null ? "local" : existing.getSource())
                : source;
        try {
            write(skillFile(directory, skillName), bytes);
            manifest.put(skillName, meta);
            writeManifest(directory, manifest);
            return get(botId, skillName);
        } catch (IOException exception) {
            throw failure("无法保存 Skill");
        }
    }

    public synchronized BotSkill setEnabled(String botId, String name, boolean enabled) {
        String skillName = name(name);
        Path directory = directory(botId);
        Map<String, SkillMeta> manifest = manifest(directory);
        SkillMeta meta = manifest.get(skillName);
        if (meta == null || Files.isSymbolicLink(directory.resolve(skillName))
                || !Files.isRegularFile(skillFile(directory, skillName), LinkOption.NOFOLLOW_LINKS)) {
            throw new ChatException(ChatException.Reason.NOT_FOUND, "Skill 不存在");
        }
        meta.enabled = enabled;
        meta.updatedAt = System.currentTimeMillis();
        try {
            writeManifest(directory, manifest);
            return get(botId, skillName);
        } catch (IOException exception) {
            throw failure("无法更新 Skill");
        }
    }

    public synchronized void delete(String botId, String name) {
        String skillName = name(name);
        Path directory = directory(botId);
        Map<String, SkillMeta> manifest = manifest(directory);
        if (manifest.remove(skillName) == null) {
            throw new ChatException(ChatException.Reason.NOT_FOUND, "Skill 不存在");
        }
        try {
            Path skillDirectory = directory.resolve(skillName);
            if (Files.exists(skillDirectory, LinkOption.NOFOLLOW_LINKS)) {
                try (java.util.stream.Stream<Path> stream = Files.walk(skillDirectory)) {
                    for (Path path : stream.sorted(Comparator.reverseOrder()).toList()) {
                        Files.deleteIfExists(path);
                    }
                }
            }
            writeManifest(directory, manifest);
        } catch (IOException exception) {
            throw failure("无法删除 Skill");
        }
    }

    public synchronized String forPrompt(String botId) {
        List<BotSkill> enabled = list(botId).stream()
                .map(summary -> get(botId, summary.getName()))
                .filter(BotSkill::isEnabled)
                .toList();
        if (enabled.isEmpty()) {
            return "";
        }
        StringBuilder prompt = new StringBuilder(
                "\n\nUser-managed skills. When a request matches a skill, follow its procedure, output format, "
                        + "required fields and acceptance criteria:\n"
        );
        int bytes = prompt.toString().getBytes(StandardCharsets.UTF_8).length;
        for (BotSkill skill : enabled) {
            String block = "\n## " + skill.getName() + "\n"
                    + skill.getDescription() + "\n\n"
                    + skill.getBody().strip() + "\n";
            int blockBytes = block.getBytes(StandardCharsets.UTF_8).length;
            if (bytes + blockBytes > PROMPT_MAX_BYTES) {
                prompt.append("\nAdditional enabled skills are omitted because the Skills context limit was reached.");
                break;
            }
            prompt.append(block);
            bytes += blockBytes;
        }
        return prompt.toString();
    }

    private BotSkill readOrNull(Path directory, String name, SkillMeta meta) {
        if (Files.isSymbolicLink(directory.resolve(name))) {
            return null;
        }
        Path file = skillFile(directory, name);
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            return null;
        }
        try {
            byte[] bytes = Files.readAllBytes(file);
            String text = new String(bytes, StandardCharsets.UTF_8);
            ParsedSkill parsed = parse(text);
            if (!name.equals(parsed.name)) {
                return null;
            }
            return new BotSkill(
                    name,
                    parsed.description,
                    meta.enabled,
                    meta.source,
                    digest(bytes),
                    meta.createdAt,
                    Files.getLastModifiedTime(file, LinkOption.NOFOLLOW_LINKS).toMillis(),
                    warnings(text),
                    text,
                    parsed.body
            );
        } catch (IOException | ChatException exception) {
            return null;
        }
    }

    private BotSkillSummary summary(BotSkill skill) {
        return new BotSkillSummary(
                skill.getName(),
                skill.getDescription(),
                skill.isEnabled(),
                skill.getSource(),
                skill.getRevision(),
                skill.getCreatedAt(),
                skill.getUpdatedAt(),
                skill.getWarnings()
        );
    }

    private ParsedSkill parse(String raw) {
        String text = raw == null ? "" : raw;
        Matcher matcher = FRONTMATTER.matcher(text);
        if (!matcher.matches()) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST,
                    "SKILL.md 顶部必须包含 YAML frontmatter（---）");
        }
        Map<String, String> fields = new LinkedHashMap<>();
        for (String line : matcher.group(1).lines().toList()) {
            int colon = line.indexOf(':');
            if (colon > 0) {
                fields.put(line.substring(0, colon).strip().toLowerCase(),
                        unquote(line.substring(colon + 1).strip()));
            }
        }
        String skillName = name(fields.getOrDefault("name", ""));
        String description = fields.getOrDefault("description", "").strip();
        if (description.isEmpty() || description.length() > DESCRIPTION_MAX) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST,
                    "SKILL.md description 必填，且不能超过 1024 个字符");
        }
        return new ParsedSkill(skillName, description, matcher.group(2));
    }

    private Map<String, SkillMeta> manifest(Path directory) {
        Path file = directory.resolve("skills.json");
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            return new LinkedHashMap<>();
        }
        try {
            Map<String, SkillMeta> stored = JSON.readValue(file.toFile(), META_TYPE);
            Map<String, SkillMeta> safe = new LinkedHashMap<>();
            for (Map.Entry<String, SkillMeta> entry : stored.entrySet()) {
                if (NAME.matcher(entry.getKey()).matches() && entry.getValue() != null) {
                    safe.put(entry.getKey(), entry.getValue());
                }
            }
            return safe;
        } catch (IOException exception) {
            return new LinkedHashMap<>();
        }
    }

    private void maybeDiscover(Path directory, Map<String, SkillMeta> manifest) {
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (java.util.stream.Stream<Path> stream = Files.list(directory)) {
            boolean changed = false;
            for (Path child : stream.filter(Files::isDirectory).toList()) {
                String name = child.getFileName().toString();
                if (!NAME.matcher(name).matches() || manifest.containsKey(name) || Files.isSymbolicLink(child)) {
                    continue;
                }
                Path skillFile = child.resolve("SKILL.md");
                if (!Files.isRegularFile(skillFile, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                SkillMeta meta = new SkillMeta();
                meta.enabled = false;
                meta.source = "local-file";
                meta.createdAt = System.currentTimeMillis();
                meta.updatedAt = meta.createdAt;
                manifest.put(name, meta);
                changed = true;
            }
            if (changed) {
                writeManifest(directory, manifest);
            }
        } catch (IOException ignored) {
        }
    }

    private void writeManifest(Path directory, Map<String, SkillMeta> manifest) throws IOException {
        write(directory.resolve("skills.json"), JSON.writeValueAsBytes(manifest));
    }

    private Path directory(String botId) {
        if (!botId.matches("[a-zA-Z0-9_-]{1,128}")) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "Bot ID 无效");
        }
        Path directory = root.resolve(botId);
        if (Files.isSymbolicLink(directory)) {
            throw failure("无法访问 Skill 存储");
        }
        return directory;
    }

    private Path skillFile(Path directory, String name) {
        return directory.resolve(name).resolve("SKILL.md");
    }

    private static String name(String value) {
        String name = value == null ? "" : value.strip();
        if (name.length() > 64 || !NAME.matcher(name).matches()) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST,
                    "Skill 名称只能使用小写字母、数字和连字符");
        }
        return name;
    }

    private static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static List<String> warnings(String text) {
        List<String> warnings = new ArrayList<>();
        if (Pattern.compile("[A-Za-z0-9+/]{120,}={0,2}").matcher(text).find()) {
            warnings.add("包含很长的 Base64 内容，请确认没有隐藏载荷");
        }
        if (Pattern.compile("\\b(curl|wget)\\b[^\\n]{0,200}\\|\\s*(ba|z|da)?sh\\b")
                .matcher(text).find()) {
            warnings.add("包含 curl|sh 下载执行命令，请谨慎启用");
        }
        if (Pattern.compile("[\\u200b-\\u200f\\u202a-\\u202e\\u2060-\\u2064\\ufeff]")
                .matcher(text).find()) {
            warnings.add("包含不可见 Unicode 字符");
        }
        return List.copyOf(warnings);
    }

    private static String unquote(String value) {
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            return value.substring(1, value.length() - 1)
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\");
        }
        if (value.length() >= 2 && value.startsWith("'") && value.endsWith("'")) {
            return value.substring(1, value.length() - 1).replace("''", "'");
        }
        return value;
    }

    private static void write(Path target, byte[] content) throws IOException {
        Path parent = target.getParent();
        Files.createDirectories(parent);
        Path staged = parent.getFileSystem().supportedFileAttributeViews().contains("posix")
                ? Files.createTempFile(parent, ".skill-", ".tmp", PosixFilePermissions.asFileAttribute(
                        PosixFilePermissions.fromString("rw-------")))
                : Files.createTempFile(parent, ".skill-", ".tmp");
        try {
            Files.write(staged, content);
            Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(staged);
        }
    }

    private static ChatException failure(String message) {
        return new ChatException(ChatException.Reason.INTERNAL, message);
    }

    private static final class ParsedSkill {

        private final String name;
        private final String description;
        private final String body;

        private ParsedSkill(String name, String description, String body) {
            this.name = name;
            this.description = description;
            this.body = body;
        }
    }

    @Getter
    @Setter
    @NoArgsConstructor
    public static final class SkillMeta {

        private boolean enabled;
        private String source = "local";
        private long createdAt;
        private long updatedAt;
    }
}
