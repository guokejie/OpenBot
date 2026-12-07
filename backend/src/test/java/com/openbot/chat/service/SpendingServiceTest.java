package com.openbot.chat.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.bot.repository.BotRepository;
import com.openbot.chat.controller.SpendingController;
import com.openbot.chat.domain.AgentTurnRecord;
import com.openbot.chat.domain.ChatException;
import com.openbot.chat.repository.AgentTurnRepository;
import com.openbot.chat.repository.ChatRepository;
import com.openbot.chat.repository.UsageRepository;
import com.openbot.chat.vo.SpendingVo;
import com.openbot.common.http.ApiValidationExceptionHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class SpendingServiceTest {

    @TempDir
    Path temp;

    @Test
    void countsTheLatestTurnSnapshotAndPricesCachedInputSeparately() {
        String file = temp.resolve("usage.db").toString();
        new BotRepository(file);
        ChatRepository chats = new ChatRepository(file);
        AgentTurnRepository turns = new AgentTurnRepository(file, new ObjectMapper());
        SpendingService spending = new SpendingService(new UsageRepository(file));
        String thread = chats.createThread("frontend", "用量测试", null).getId();
        long started = Instant.parse("2026-12-01T15:55:00Z").toEpochMilli();
        turns.create("run", thread, null, started);
        Map<String, Object> first = Map.of("botId", "frontend", "botName", "执行时名称",
                "modelId", "gpt-6.2-sol", "inputTokens", 50_000, "cachedInputTokens", 0, "outputTokens", 1_000);
        Map<String, Object> last = Map.of("botId", "frontend", "botName", "执行时名称",
                "modelId", "gpt-6.2-sol", "inputTokens", 100_000, "cachedInputTokens", 20_000, "outputTokens", 10_000);
        turns.appendEvent("run", thread, "turn.usage", first, started + 1);
        turns.appendEvent("run", thread, "turn.usage", last, started + 600_000);
        chats.deleteThread(thread);

        SpendingVo report = spending.report("month", "Asia/Shanghai", Instant.parse("2026-12-02T02:00:00Z"));

        assertThat(report.getFrom()).isEqualTo("2026-12-01");
        assertThat(report.getThrough()).isEqualTo("2026-12-02");
        assertThat(report.getTotals().getTurns()).isEqualTo(1);
        assertThat(report.getTotals().getInputTokens()).isEqualTo(100_000);
        assertThat(report.getTotals().getCachedInputTokens()).isEqualTo(20_000);
        assertThat(report.getTotals().getOutputTokens()).isEqualTo(10_000);
        assertThat(report.getTotals().getEstimatedUsd()).isEqualByComparingTo("0.262");
        assertThat(report.getDaily().getFirst().getTotals().getTurns()).isEqualTo(1);
        assertThat(report.getDaily().getLast().getTotals().getTurns()).isZero();
        assertThat(report.getBots().getFirst().getLabel()).isEqualTo("执行时名称");
        assertThat(report.getModels().getFirst().getLabel()).isEqualTo("gpt-6.2-sol");
    }

    @Test
    void servesTheReportAndRejectsUnsupportedPeriods() throws Exception {
        String file = temp.resolve("empty.db").toString();
        new BotRepository(file);
        new ChatRepository(file);
        new AgentTurnRepository(file, new ObjectMapper());
        SpendingService spending = new SpendingService(new UsageRepository(file));
        MockMvc http = MockMvcBuilders.standaloneSetup(new SpendingController(spending))
                .setControllerAdvice(new ApiValidationExceptionHandler()).build();

        http.perform(get("/api/usage/spending").param("period", "30d").param("timezone", "Asia/Shanghai"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.timezone").value("Asia/Shanghai"))
                .andExpect(jsonPath("$.data.daily.length()").value(30))
                .andExpect(jsonPath("$.data.totals.turns").value(0));
        http.perform(get("/api/usage/spending").param("period", "year"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void exportsRunHistoryAndKeepsReportedBillingSeparateFromSubscriptionEstimates() throws Exception {
        String file = temp.resolve("breakdown.db").toString();
        new BotRepository(file);
        ChatRepository chats = new ChatRepository(file);
        AgentTurnRepository turns = new AgentTurnRepository(file, new ObjectMapper());
        SpendingService spending = new SpendingService(new UsageRepository(file));
        String thread = chats.createThread("frontend", "private title", null).getId();
        long started = Instant.now().toEpochMilli() - 100;
        AgentTurnRecord subscription = turns.create("plan-run", thread, null, started, "private prompt", List.of());
        turns.appendEvent(subscription.getId(), thread, "turn.usage", Map.of(
                "botId", "frontend", "botName", "=Unsafe label", "modelId", "gpt-6.2-sol",
                "providerId", "codex", "origin", "manual", "billingKind", "subscription", "inputTokens", 100_000
        ), started + 1);
        turns.settle(subscription, "completed", null, null, List.of());
        AgentTurnRecord api = turns.create("api-run", thread, null, started + 3);
        turns.appendEvent(api.getId(), thread, "turn.usage", Map.of(
                "botId", "frontend", "botName", "=Unsafe label", "modelId", "gpt-6.2-sol",
                "providerId", "codex", "origin", "automation", "billingKind", "metered",
                "inputTokens", 30_000, "reportedCostUsd", 0.75
        ), started + 4);
        turns.settle(api, "failed", "test", null, List.of());

        SpendingVo report = spending.report("7d", "UTC");
        assertThat(report.getTotals().getEstimatedUsd()).isEqualByComparingTo("0.20");
        assertThat(report.getTotals().getReportedUsd()).isEqualByComparingTo("0.75");
        assertThat(report.getTotals().getBilledUsd()).isEqualByComparingTo("0.75");
        assertThat(report.getTotals().getSubscriptionUsd()).isEqualByComparingTo("0.20");
        assertThat(report.getEngines().getFirst().getLabel()).isEqualTo("Codex");
        assertThat(report.getOrigins()).extracting(SpendingVo.Bucket::getKey).containsExactly("automation", "manual");

        MockMvc http = MockMvcBuilders.standaloneSetup(new SpendingController(spending)).build();
        http.perform(get("/api/usage/spending/runs").param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hasMore").value(true))
                .andExpect(jsonPath("$.data.runs[0].outcome").value("failed"))
                .andExpect(jsonPath("$.data.runs[0].costSource").value("reported"))
                .andExpect(jsonPath("$.data.runs[0].traceAvailable").value(true));
        http.perform(get("/api/usage/spending.csv"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString("openbot-spending.csv")))
                .andExpect(content().string(containsString("'=Unsafe label")));
        assertThat(spending.csv("7d", "UTC").lines()).hasSize(3);
        assertThat(spending.csv("7d", "UTC")).doesNotContain("private title", "private prompt");
    }

    @Test
    void backfillsLegacyTokensWithoutGuessingHistoricalModelsOrPrices() throws Exception {
        String file = temp.resolve("legacy.db").toString();
        new BotRepository(file);
        ChatRepository chats = new ChatRepository(file);
        AgentTurnRepository turns = new AgentTurnRepository(file, new ObjectMapper());
        String thread = chats.createThread("backend", "旧会话", null).getId();
        long started = Instant.parse("2026-11-30T17:00:00Z").toEpochMilli();
        turns.create("legacy", thread, null, started);
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file);
             Statement statement = connection.createStatement()) {
            statement.execute("DROP TRIGGER agent_usage_snapshot");
            statement.execute("DROP TRIGGER agent_usage_outcome");
            statement.execute("DROP TABLE agent_usage");
        }
        turns.appendEvent("legacy", thread, "turn.usage", Map.of("input", 10, "output", 5), started + 1);
        turns.appendEvent("legacy", thread, "turn.usage", Map.of("input", 20, "cacheRead", 30, "output", 8), started + 2);
        new AgentTurnRepository(file, new ObjectMapper());

        SpendingService spending = new SpendingService(new UsageRepository(file));
        Instant now = Instant.parse("2026-12-01T02:00:00Z");
        SpendingVo report = spending.report("month", "Asia/Shanghai", now);
        assertThat(report.getTotals().getInputTokens()).isEqualTo(20);
        assertThat(report.getTotals().getCachedInputTokens()).isEqualTo(20);
        assertThat(report.getTotals().getUnpricedTurns()).isEqualTo(1);
        assertThat(report.getTotals().getEstimatedUsd()).isNull();
        assertThat(report.getModels().getFirst().getLabel()).isEqualTo("模型未记录");
        assertThat(spending.report("month", "UTC", now).getTotals().getTurns()).isZero();
        assertThatThrownBy(() -> spending.report("year", "UTC", now)).isInstanceOf(ChatException.class);
    }
}
