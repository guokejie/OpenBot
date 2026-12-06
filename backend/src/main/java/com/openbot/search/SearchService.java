package com.openbot.search;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.openbot.bot.domain.BotMemory;
import com.openbot.bot.domain.BotRecord;
import com.openbot.bot.repository.BotMemoryStore;
import com.openbot.bot.repository.BotSkillStore;
import com.openbot.bot.domain.BotSkill;
import com.openbot.bot.domain.BotSkillSummary;
import com.openbot.bot.domain.MemoryTopic;
import com.openbot.bot.domain.MemoryTopicSummary;
import com.openbot.bot.service.BotService;
import com.openbot.chat.domain.ChatException;
import com.openbot.chat.repository.ChatRepository;
import com.openbot.search.domain.SearchHit;
import org.springframework.stereotype.Service;

@Service
public class SearchService {

    private static final int RESULT_LIMIT = 40;
    private static final int MEMORY_LIMIT = 8;
    private static final int SKILL_LIMIT = 8;
    private static final int MESSAGE_LIMIT = 30;
    private static final int SNIPPET_RADIUS = 100;

    private final BotService bots;
    private final ChatRepository chats;
    private final BotMemoryStore memory;
    private final BotSkillStore skills;

    public SearchService(
            BotService bots,
            ChatRepository chats,
            BotMemoryStore memory,
            BotSkillStore skills
    ) {
        this.bots = bots;
        this.chats = chats;
        this.memory = memory;
        this.skills = skills;
    }

    public List<SearchHit> search(String rawQuery) {
        String query = rawQuery == null ? "" : rawQuery.trim();
        if (query.isEmpty()) {
            return List.of();
        }
        if (query.length() > 200) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "搜索内容不能超过 200 个字符");
        }
        List<SearchHit> hits = new ArrayList<>();
        String normalized = query.toLowerCase(Locale.ROOT);
        int memoryHits = 0;
        for (BotRecord bot : bots.list()) {
            BotMemory notes = memory.forTurn(bot.getId());
            if (!notes.isEnabled() || notes.getText().isBlank()) {
                continue;
            }
            for (String line : notes.getText().lines().toList()) {
                if (memoryHits < MEMORY_LIMIT && line.toLowerCase(Locale.ROOT).contains(normalized)) {
                    hits.add(new SearchHit(
                            "memory",
                            bot.getId(),
                            bot.getName(),
                            null,
                            null,
                            null,
                            "Bot 记忆",
                            snippet(line, query),
                            bot.getUpdatedAt()
                    ));
                    memoryHits++;
                }
            }
            for (MemoryTopicSummary topic : notes.getTopics()) {
                if (memoryHits >= MEMORY_LIMIT) {
                    break;
                }
                MemoryTopic detail = memory.topic(bot.getId(), topic.getName());
                int index = detail.getText().toLowerCase(Locale.ROOT).indexOf(normalized);
                if (index >= 0) {
                    hits.add(new SearchHit(
                            "memory",
                            bot.getId(),
                            bot.getName(),
                            null,
                            null,
                            null,
                            "记忆主题 · " + topic.getTitle(),
                            snippet(detail.getText(), query),
                            topic.getUpdatedAt()
                    ));
                    memoryHits++;
                }
            }
        }
        for (SearchHit hit : chats.searchMessages(query, MESSAGE_LIMIT)) {
            hits.add(new SearchHit(
                    hit.getType(),
                    hit.getBotId(),
                    hit.getBotName(),
                    hit.getThreadId(),
                    hit.getThreadTitle(),
                    hit.getMessageId(),
                    hit.getTitle(),
                    snippet(hit.getSnippet(), query),
                    hit.getCreatedAt()
            ));
            if (hits.size() >= RESULT_LIMIT) {
                break;
            }
        }
        if (hits.size() < RESULT_LIMIT) {
            for (SearchHit hit : chats.searchEvents(query, RESULT_LIMIT - hits.size())) {
                hits.add(new SearchHit(
                        hit.getType(),
                        hit.getBotId(),
                        hit.getBotName(),
                        hit.getThreadId(),
                        hit.getThreadTitle(),
                        null,
                        hit.getTitle(),
                        snippet(hit.getSnippet(), query),
                        hit.getCreatedAt()
                ));
                if (hits.size() >= RESULT_LIMIT) {
                    break;
                }
            }
        }
        if (hits.size() < RESULT_LIMIT) {
            int skillHits = 0;
            for (BotRecord bot : bots.list()) {
                for (BotSkillSummary listing : skills.list(bot.getId())) {
                    if (skillHits >= SKILL_LIMIT || hits.size() >= RESULT_LIMIT) {
                        break;
                    }
                    BotSkill detail = skills.get(bot.getId(), listing.getName());
                    String searchable = (detail.getName() + " " + detail.getDescription() + " " + detail.getBody())
                            .toLowerCase(Locale.ROOT);
                    if (!searchable.contains(normalized)) {
                        continue;
                    }
                    hits.add(new SearchHit(
                            "skill",
                            bot.getId(),
                            bot.getName(),
                            null,
                            null,
                            null,
                            "Skill · " + detail.getName(),
                            snippet(detail.getDescription() + "\n" + detail.getBody(), query),
                            detail.getUpdatedAt()
                    ));
                    skillHits++;
                }
            }
        }
        return List.copyOf(hits);
    }

    private static String snippet(String text, String query) {
        String source = text == null ? "" : text.replaceAll("\\s+", " ").trim();
        int index = source.toLowerCase(Locale.ROOT).indexOf(query.toLowerCase(Locale.ROOT));
        if (index < 0 || source.length() <= SNIPPET_RADIUS * 2) {
            return source.length() > SNIPPET_RADIUS * 2
                    ? source.substring(0, SNIPPET_RADIUS * 2) + "…"
                    : source;
        }
        int start = Math.max(0, index - SNIPPET_RADIUS);
        int end = Math.min(source.length(), index + query.length() + SNIPPET_RADIUS);
        return (start > 0 ? "…" : "") + source.substring(start, end) + (end < source.length() ? "…" : "");
    }
}
