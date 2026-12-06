package com.openbot.search;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.openbot.bot.domain.BotMemory;
import com.openbot.bot.domain.BotRecord;
import com.openbot.bot.repository.BotMemoryStore;
import com.openbot.bot.service.BotService;
import com.openbot.chat.domain.ChatException;
import com.openbot.chat.repository.ChatRepository;
import com.openbot.search.domain.SearchHit;
import org.springframework.stereotype.Service;

@Service
public class SearchService {

    private static final int RESULT_LIMIT = 40;
    private static final int MEMORY_LIMIT = 8;
    private static final int MESSAGE_LIMIT = 30;
    private static final int SNIPPET_RADIUS = 100;

    private final BotService bots;
    private final ChatRepository chats;
    private final BotMemoryStore memory;

    public SearchService(BotService bots, ChatRepository chats, BotMemoryStore memory) {
        this.bots = bots;
        this.chats = chats;
        this.memory = memory;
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
