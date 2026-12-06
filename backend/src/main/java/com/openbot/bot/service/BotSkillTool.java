package com.openbot.bot.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

import com.openbot.bot.domain.BotSkill;
import com.openbot.bot.domain.BotSkillSummary;
import com.openbot.bot.repository.BotSkillStore;
import com.openbot.chat.domain.ChatException;
import com.openbot.chat.runtime.McpServerMount;
import lombok.AllArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class BotSkillTool {

    public static final String LIST_NAME = "skills_list";
    public static final String MANAGE_NAME = "skill_manage";
    public static final List<Map<String, Object>> DEFINITIONS = List.of(
            Map.of(
                    "name", LIST_NAME,
                    "description", "List this bot's skills, including enabled and disabled skills. Use this before "
                            + "changing or creating a skill.",
                    "inputSchema", Map.of(
                            "type", "object",
                            "properties", Map.of(
                                    "query", Map.of("type", "string", "description", "Optional words describing the task")
                            ),
                            "additionalProperties", false
                    )
            ),
            Map.of(
                    "name", MANAGE_NAME,
                    "description", "Read, create, update, enable, disable or delete this bot's SKILL.md. A new skill "
                            + "created by a bot stays disabled until the person reviews and enables it.",
                    "inputSchema", Map.of(
                            "type", "object",
                            "properties", Map.of(
                                    "action", Map.of(
                                            "type", "string",
                                            "enum", List.of("read", "create", "update", "enable", "disable", "delete")
                                    ),
                                    "skill_name", Map.of("type", "string", "description", "Name from skills_list"),
                                    "skill_md", Map.of(
                                            "type", "string",
                                            "description", "Full SKILL.md with YAML frontmatter for create or update"
                                    ),
                                    "revision", Map.of(
                                            "type", "string",
                                            "description", "Optional revision loaded before an update"
                                    )
                            ),
                            "required", List.of("action"),
                            "additionalProperties", false
                    )
            )
    );

    private final BotSkillStore skills;
    private final String port;
    private final Map<String, Grant> grants = new ConcurrentHashMap<>();

    public BotSkillTool(
            BotSkillStore skills,
            @Value("${local.server.port:${server.port:8080}}") String port
    ) {
        this.skills = skills;
        this.port = port;
    }

    public McpServerMount open(String botId, BooleanSupplier active) {
        String token = UUID.randomUUID().toString();
        grants.put(token, new Grant(botId, active));
        return new McpServerMount("http://127.0.0.1:" + port + "/api/internal/bot-skills/mcp/" + token, token);
    }

    public void close(McpServerMount mount) {
        if (mount != null) {
            grants.remove(mount.getToken());
        }
    }

    public boolean active(String token) {
        Grant grant = grants.get(token);
        return grant != null && grant.active.getAsBoolean();
    }

    public List<BotSkillSummary> list(String token, String query) {
        String words = query == null ? "" : query.strip().toLowerCase();
        return skills.list(grant(token).botId).stream()
                .filter(skill -> words.isEmpty()
                        || skill.getName().contains(words)
                        || skill.getDescription().toLowerCase().contains(words))
                .toList();
    }

    public String read(String token, String name) {
        return skills.get(grant(token).botId, nameRequired(name)).getText();
    }

    public BotSkill create(String token, String markdown) {
        BotSkill parsed = skills.save(
                grant(token).botId,
                skillName(markdown),
                markdown,
                false,
                null,
                "conversation"
        );
        return parsed;
    }

    public BotSkill update(String token, String markdown, String revision) {
        if (revision == null || revision.isBlank()) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "更新 Skill 前需要提供 revision");
        }
        String name = skillName(markdown);
        BotSkill existing = skills.get(grant(token).botId, name);
        return skills.save(
                grant(token).botId,
                name,
                markdown,
                existing.isEnabled(),
                revision,
                "conversation"
        );
    }

    public BotSkill setEnabled(String token, String name, boolean enabled) {
        return skills.setEnabled(grant(token).botId, nameRequired(name), enabled);
    }

    public void delete(String token, String name) {
        skills.delete(grant(token).botId, nameRequired(name));
    }

    public String renderList(List<BotSkillSummary> list) {
        if (list.isEmpty()) {
            return "No skills found.";
        }
        return list.stream()
                .map(skill -> "- " + skill.getName()
                        + (skill.isEnabled() ? " [enabled]" : " [disabled]")
                        + ": " + skill.getDescription())
                .collect(Collectors.joining("\n"));
    }

    private Grant grant(String token) {
        Grant grant = grants.get(token);
        if (grant == null || !grant.active.getAsBoolean()) {
            throw new ChatException(ChatException.Reason.CONFLICT, "这个 Skill 工具会话已结束。");
        }
        return grant;
    }

    private static String skillName(String markdown) {
        if (markdown == null) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "缺少 SKILL.md 内容");
        }
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("(?m)^name:\\s*(.+)$")
                .matcher(markdown);
        if (!matcher.find()) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "SKILL.md 缺少 name");
        }
        String value = matcher.group(1).strip();
        return nameRequired(value.replace("\"", "").replace("'", ""));
    }

    private static String nameRequired(String name) {
        if (name == null || name.isBlank()) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "缺少 skill_name");
        }
        return name.strip();
    }

    @AllArgsConstructor
    private static final class Grant {

        private final String botId;
        private final BooleanSupplier active;
    }
}
