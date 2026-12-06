package com.openbot.bot.memory;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.bot.domain.BotMemory;
import com.openbot.bot.domain.BotRecord;
import com.openbot.bot.domain.MemoryTopic;
import com.openbot.bot.repository.BotMemoryStore;
import com.openbot.bot.service.BotService;
import com.openbot.chat.domain.ChatException;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class MemoryCaptureService {

    private static final int MAX_CANDIDATES = 8;
    private static final int MAX_TRANSCRIPT_CHARS = 24_000;
    private static final int MAX_NOTEBOOK_CHARS = 24_000;
    private static final double MIN_CONFIDENCE = 0.6;
    private static final Pattern TOPIC_NAME = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");
    private static final Pattern SECRET = Pattern.compile(
            "(?i)(\\b(?:api[ _-]?key|access[ _-]?token|refresh[ _-]?token|password|token)\\b\\s*[:=]"
                    + "|\\bsk-[a-z0-9_-]{12,}|\\bgh[pousr]_[a-z0-9]{12,}|\\bgithub_pat_[a-z0-9_]{12,})");
    private static final Set<String> KINDS = Set.of("preference", "fact", "decision", "outcome");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final BotMemoryStore memory;
    private final BotService bots;
    private final MemoryExtractionClient extractor;
    private final boolean enabled;
    private final long quietMillis;
    private final int maxTurns;
    private final Object lock = new Object();
    private final Map<String, PendingCapture> pending = new HashMap<>();
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("openbot-memory-capture-timer-", 0).factory()
    );
    private final ExecutorService worker = Executors.newSingleThreadExecutor(
            Thread.ofVirtual().name("openbot-memory-capture-", 0).factory()
    );

    public MemoryCaptureService(
            BotMemoryStore memory,
            BotService bots,
            MemoryExtractionClient extractor,
            @Value("${openbot.memory.capture-enabled:true}") boolean enabled,
            @Value("${openbot.memory.capture-quiet-ms:120000}") long quietMillis,
            @Value("${openbot.memory.capture-max-turns:6}") int maxTurns
    ) {
        this.memory = memory;
        this.bots = bots;
        this.extractor = extractor;
        this.enabled = enabled;
        this.quietMillis = Math.max(1_000, quietMillis);
        this.maxTurns = Math.max(1, maxTurns);
    }

    public void noteTurn(
            String botId,
            String threadId,
            String threadTitle,
            String prompt,
            String answer,
            String turnId
    ) {
        if (!enabled || prompt == null || prompt.isBlank() || answer == null || answer.isBlank()) {
            return;
        }
        BotMemory state;
        try {
            state = memory.get(botId);
        } catch (RuntimeException exception) {
            log.debug("Could not inspect memory capture setting for {}: {}", botId, exception.getMessage());
            return;
        }
        if (!state.isEnabled() || !state.isAutoCapture()) {
            return;
        }
        String key = botId + "\n" + threadId;
        synchronized (lock) {
            PendingCapture batch = pending.computeIfAbsent(key, ignored ->
                    new PendingCapture(botId, threadId, threadTitle, new ArrayList<>()));
            batch.turns.add(new MemoryCaptureTurn(prompt, answer, turnId));
            if (batch.timer != null) {
                batch.timer.cancel(false);
            }
            if (batch.turns.size() >= maxTurns) {
                flushLocked(key);
            } else {
                batch.timer = timer.schedule(
                        () -> flush(key),
                        quietMillis,
                        TimeUnit.MILLISECONDS
                );
            }
        }
    }

    public void flush(String botId, String threadId) {
        flush(botId + "\n" + threadId);
    }

    public void awaitIdle() {
        try {
            worker.submit(() -> {
            }).get(5, TimeUnit.SECONDS);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    @PreDestroy
    public void close() {
        synchronized (lock) {
            for (PendingCapture batch : pending.values()) {
                if (batch.timer != null) {
                    batch.timer.cancel(false);
                }
            }
            pending.clear();
        }
        timer.shutdownNow();
        worker.shutdownNow();
    }

    private void flush(String key) {
        synchronized (lock) {
            flushLocked(key);
        }
    }

    private void flushLocked(String key) {
        PendingCapture batch = pending.remove(key);
        if (batch == null) {
            return;
        }
        if (batch.timer != null) {
            batch.timer.cancel(false);
        }
        if (!batch.turns.isEmpty()) {
            worker.submit(() -> capture(batch));
        }
    }

    private void capture(PendingCapture batch) {
        try {
            BotMemory current = memory.get(batch.botId);
            if (!current.isEnabled() || !current.isAutoCapture()) {
                return;
            }
            BotRecord bot = bots.get(batch.botId);
            String answer = extractor.extract(bot.getAiModel(), prompt(bot, batch, current));
            if (answer == null || answer.isBlank()) {
                return;
            }
            List<Candidate> candidates = candidates(answer, batch.turns);
            int added = 0;
            for (Candidate candidate : candidates) {
                if (duplicate(batch.botId, candidate)) {
                    continue;
                }
                String entry = "- " + LocalDate.now() + " · from chat \"" + cleanTitle(batch.threadTitle)
                        + "\" · " + candidate.text;
                if (candidate.topic != null) {
                    appendTopic(batch.botId, candidate.topic, candidate.topicTitle, entry);
                } else {
                    memory.append(batch.botId, entry, "upkeep", "capture");
                }
                added++;
            }
            if (added > 0) {
                log.info("Memory capture added {} item(s) for bot {}", added, batch.botId);
            }
        } catch (RuntimeException exception) {
            log.debug("Memory capture failed for bot {}: {}", batch.botId, exception.getMessage());
        }
    }

    private String prompt(BotRecord bot, PendingCapture batch, BotMemory current) {
        StringBuilder transcript = new StringBuilder();
        for (MemoryCaptureTurn turn : batch.turns) {
            appendBounded(transcript, "\nPerson: " + clip(turn.getPrompt(), 4_000));
            appendBounded(transcript, "\n" + bot.getName() + ": " + clip(turn.getAnswer(), 4_000));
            if (transcript.length() >= MAX_TRANSCRIPT_CHARS) {
                break;
            }
        }
        String topics = current.getTopics().stream()
                .map(topic -> "- " + topic.getName() + ": " + topic.getTitle())
                .reduce("", (left, right) -> left + right + "\n");
        return """
                You are the memory-capture step for an assistant named %s. You have no tools.
                Read only the conversation below and return only a JSON array.

                Keep only lasting preferences, facts, decisions or verified outcomes stated by the person.
                Never infer a fact from a question, hypothetical, task request or the assistant's suggestion.
                Never keep passwords, keys, tokens, one-off task status, or instructions for one reply.
                A standing rule for how to perform a kind of task belongs in a Skill, not memory.
                Each preference or fact must include evidence copied exactly from the person's words.
                Choose a lowercase topic only when the fact is specifically about a project, person or domain.
                Return at most 8 items with:
                {"text":"self-contained third-person fact","kind":"preference|fact|decision|outcome",
                 "evidence":"exact user words","confidence":0.0,
                 "topic":"optional-lowercase-name","topicTitle":"optional display title"}

                Current MEMORY.md:
                %s

                Existing topics:
                %s

                Conversation:
                %s
                """.formatted(
                bot.getName(),
                clip(current.getText(), MAX_NOTEBOOK_CHARS),
                topics.isBlank() ? "(none)" : topics,
                transcript
        );
    }

    private List<Candidate> candidates(String raw, List<MemoryCaptureTurn> turns) {
        int start = raw.indexOf('[');
        int end = raw.lastIndexOf(']');
        if (start < 0 || end <= start) {
            return List.of();
        }
        try {
            JsonNode array = JSON.readTree(raw.substring(start, end + 1));
            if (array == null || !array.isArray()) {
                return List.of();
            }
            List<Candidate> candidates = new ArrayList<>();
            for (JsonNode item : array) {
                Candidate candidate = candidate(item, turns);
                if (candidate != null) {
                    candidates.add(candidate);
                }
                if (candidates.size() >= MAX_CANDIDATES) {
                    break;
                }
            }
            return candidates;
        } catch (Exception exception) {
            return List.of();
        }
    }

    private Candidate candidate(JsonNode item, List<MemoryCaptureTurn> turns) {
        String text = item.path("text").asText("").replaceAll("\\s+", " ").strip();
        String kind = item.path("kind").asText("");
        String evidence = item.path("evidence").asText("").replaceAll("\\s+", " ").strip();
        double confidence = item.path("confidence").asDouble(0);
        if (text.length() < 5 || text.length() > 1000 || !KINDS.contains(kind)
                || confidence < MIN_CONFIDENCE || SECRET.matcher(text).find()) {
            return null;
        }
        if (("preference".equals(kind) || "fact".equals(kind)) && !evidenceSupported(evidence, turns)) {
            return null;
        }
        if (!evidence.isBlank() && !evidenceSupported(evidence, turns, true)) {
            return null;
        }
        String topic = item.path("topic").asText("").strip().toLowerCase(Locale.ROOT);
        if (!topic.isBlank() && !TOPIC_NAME.matcher(topic).matches()) {
            topic = "";
        }
        return new Candidate(
                text,
                kind,
                evidence,
                topic.isBlank() ? null : topic,
                item.path("topicTitle").asText("").replaceAll("[\\r\\n]+", " ").strip(),
                confidence
        );
    }

    private boolean evidenceSupported(String evidence, List<MemoryCaptureTurn> turns) {
        return evidenceSupported(evidence, turns, false);
    }

    private boolean evidenceSupported(String evidence, List<MemoryCaptureTurn> turns, boolean allowAnswer) {
        String quote = evidence.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip();
        if (quote.length() < 3 || quote.contains("?") || quote.contains("？")
                || quote.contains("suppose") || quote.contains("imagine")
                || quote.contains("what if") || quote.contains("假设") || quote.contains("如果")) {
            return false;
        }
        for (MemoryCaptureTurn turn : turns) {
            String prompt = turn.getPrompt().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
            if (prompt.contains(quote)) {
                return true;
            }
            if (allowAnswer && turn.getAnswer().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").contains(quote)) {
                return true;
            }
        }
        return false;
    }

    private boolean duplicate(String botId, Candidate candidate) {
        BotMemory current = memory.get(botId);
        String needle = candidate.text.toLowerCase(Locale.ROOT);
        if (current.getText().toLowerCase(Locale.ROOT).contains(needle)) {
            return true;
        }
        if (candidate.topic == null) {
            return false;
        }
        try {
            return memory.topic(botId, candidate.topic).getText().toLowerCase(Locale.ROOT).contains(needle);
        } catch (ChatException exception) {
            return false;
        }
    }

    private void appendTopic(String botId, String topic, String title, String entry) {
        try {
            MemoryTopic current = memory.topic(botId, topic);
            String body = current.getText().isBlank() ? entry : current.getText().stripTrailing() + "\n" + entry;
            memory.writeTopic(
                    botId,
                    topic,
                    current.getTitle(),
                    body,
                    "upkeep",
                    current.getRevision()
            );
        } catch (ChatException exception) {
            if (exception.getReason() != ChatException.Reason.NOT_FOUND) {
                throw exception;
            }
            memory.writeTopic(
                    botId,
                    topic,
                    title.isBlank() ? topic : title,
                    entry,
                    "upkeep",
                    null
            );
        }
    }

    private static void appendBounded(StringBuilder target, String text) {
        if (target.length() >= MAX_TRANSCRIPT_CHARS) {
            return;
        }
        target.append(text, 0, Math.min(text.length(), MAX_TRANSCRIPT_CHARS - target.length()));
    }

    private static String clip(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }

    private static String cleanTitle(String title) {
        String value = title == null ? "" : title.replaceAll("[\\r\\n\"]+", " ").strip();
        return value.isBlank() ? "conversation" : clip(value, 80);
    }

    private static final class PendingCapture {

        private final String botId;
        private final String threadId;
        private final String threadTitle;
        private final List<MemoryCaptureTurn> turns;
        private ScheduledFuture<?> timer;

        private PendingCapture(
                String botId,
                String threadId,
                String threadTitle,
                List<MemoryCaptureTurn> turns
        ) {
            this.botId = botId;
            this.threadId = threadId;
            this.threadTitle = threadTitle;
            this.turns = turns;
        }
    }

    private static final class Candidate {

        private final String text;
        private final String kind;
        private final String evidence;
        private final String topic;
        private final String topicTitle;
        private final double confidence;

        private Candidate(
                String text,
                String kind,
                String evidence,
                String topic,
                String topicTitle,
                double confidence
        ) {
            this.text = text;
            this.kind = kind;
            this.evidence = evidence;
            this.topic = topic;
            this.topicTitle = topicTitle;
            this.confidence = confidence;
        }
    }
}
