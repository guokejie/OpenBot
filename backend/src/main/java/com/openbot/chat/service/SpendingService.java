package com.openbot.chat.service;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.openbot.chat.domain.ChatException;
import com.openbot.chat.repository.UsageRepository;
import com.openbot.chat.repository.UsageRepository.Entry;
import com.openbot.chat.vo.SpendingVo;
import com.openbot.chat.vo.SpendingVo.Bucket;
import com.openbot.chat.vo.SpendingVo.Totals;
import com.openbot.chat.vo.SpendingVo.Run;
import com.openbot.chat.vo.SpendingVo.RunPage;
import lombok.AllArgsConstructor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SpendingService {

    private final UsageRepository usage;

    public SpendingVo report(String period, String timezone) {
        return report(period, timezone, Instant.now());
    }

    SpendingVo report(String period, String timezone, Instant now) {
        Range range = range(period, timezone, now);
        Map<String, Accumulator> daily = new LinkedHashMap<>();
        range.from.datesUntil(range.through.plusDays(1)).map(LocalDate::toString)
                .forEach(date -> daily.put(date, new Accumulator(date)));
        Map<String, Accumulator> bots = new LinkedHashMap<>();
        Map<String, Accumulator> models = new LinkedHashMap<>();
        Map<String, Accumulator> engines = new LinkedHashMap<>();
        Map<String, Accumulator> origins = new LinkedHashMap<>();
        Accumulator total = new Accumulator("");
        for (Entry entry : usage.find(range.start, range.end)) {
            BigDecimal cost = cost(entry);
            String date = Instant.ofEpochMilli(entry.getStartedAt()).atZone(range.zone).toLocalDate().toString();
            total.add(entry, cost);
            daily.get(date).add(entry, cost);
            group(bots, entry.getBotId(), botName(entry), entry, cost);
            group(models, entry.getModelId(), label(entry.getModelId(), "模型未记录"), entry, cost);
            String provider = entry.getProviderId();
            group(engines, provider, "codex".equals(provider) ? "Codex" : label(provider, "引擎未记录"), entry, cost);
            group(origins, entry.getOrigin(), originLabel(entry.getOrigin()), entry, cost);
        }
        return new SpendingVo(range.from.toString(), range.through.toString(), range.zone.getId(), total.totals(),
                buckets(daily), breakdown(bots), breakdown(models), breakdown(engines), breakdown(origins));
    }

    public RunPage runs(String period, String timezone, int offset, int limit) {
        if (offset < 0 || limit < 1 || limit > 100) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "回合分页参数无效");
        }
        Range range = range(period, timezone, Instant.now());
        List<Entry> entries = usage.find(range.start, range.end, limit + 1, offset);
        return new RunPage(entries.stream().limit(limit).map(SpendingService::run).toList(), entries.size() > limit);
    }

    public String csv(String period, String timezone) {
        Range range = range(period, timezone, Instant.now());
        StringBuilder lines = new StringBuilder(
                "turn_id,started_at,finished_at,bot,engine,model,origin,status,input_tokens,cached_input_tokens,output_tokens,cost_usd,cost_source,billing_kind\r\n");
        for (Entry entry : usage.find(range.start, range.end)) {
            Run run = run(entry);
            lines.append(String.join(",",
                    cell(run.getTurnId()), cell(Instant.ofEpochMilli(run.getStartedAt()).toString()),
                    cell(run.getFinishedAt() == null ? null : Instant.ofEpochMilli(run.getFinishedAt()).toString()),
                    cell(run.getBotName()), cell(run.getProviderId()), cell(run.getModelId()), cell(run.getOrigin()),
                    cell(run.getOutcome()), Long.toString(run.getInputTokens()), Long.toString(run.getCachedInputTokens()),
                    Long.toString(run.getOutputTokens()), run.getCostUsd() == null ? "" : run.getCostUsd().toPlainString(),
                    cell(run.getCostSource()), cell(run.getBillingKind()))).append("\r\n");
        }
        return lines.toString();
    }

    private static Run run(Entry entry) {
        BigDecimal amount = cost(entry);
        String source = entry.getReportedUsd() != null ? "reported" : amount == null ? "unpriced" : "estimated";
        return new Run(entry.getTurnId(), entry.getThreadId(), entry.getBotId(), botName(entry), entry.getModelId(),
                entry.getProviderId(), entry.getOrigin(), entry.getOutcome(), entry.getStartedAt(), entry.getFinishedAt(),
                entry.getInputTokens(), entry.getCachedInputTokens(), entry.getOutputTokens(), amount, source,
                entry.getBillingKind(), entry.isTraceAvailable());
    }

    private static String cell(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.stripLeading();
        if (!trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0)) >= 0
                || !value.isEmpty() && Character.isISOControl(value.charAt(0))) {
            value = "'" + value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private static BigDecimal cost(Entry entry) {
        return entry.getReportedUsd() == null ? ModelUsagePrices.estimate(entry) : entry.getReportedUsd();
    }

    private static void group(Map<String, Accumulator> groups, String key, String label, Entry entry, BigDecimal cost) {
        groups.computeIfAbsent(key == null ? "" : key, ignored -> new Accumulator(label)).add(entry, cost);
    }

    private static String botName(Entry entry) {
        return label(entry.getBotName(), "未知 Bot");
    }

    private static String label(String text, String defaultLabel) {
        return text == null || text.isBlank() ? defaultLabel : text;
    }

    private static String originLabel(String origin) {
        return switch (origin == null ? "" : origin) {
            case "manual" -> "手动会话";
            case "room" -> "项目群聊";
            case "automation" -> "自动化";
            case "delegated" -> "子 Bot";
            case "review" -> "委派汇总";
            default -> "来源未记录";
        };
    }

    private static Range range(String period, String timezone, Instant now) {
        ZoneId zone;
        try {
            zone = ZoneId.of(timezone);
        } catch (DateTimeException exception) {
            throw new ChatException(ChatException.Reason.BAD_REQUEST, "时区无效");
        }
        LocalDate through = now.atZone(zone).toLocalDate();
        LocalDate from = switch (period) {
            case "7d" -> through.minusDays(6);
            case "30d" -> through.minusDays(29);
            case "month" -> through.withDayOfMonth(1);
            default -> throw new ChatException(ChatException.Reason.BAD_REQUEST, "统计周期无效");
        };
        return new Range(zone, from, through, from.atStartOfDay(zone).toInstant().toEpochMilli(), now.toEpochMilli() + 1);
    }

    @AllArgsConstructor
    private static final class Range {
        private final ZoneId zone;
        private final LocalDate from;
        private final LocalDate through;
        private final long start;
        private final long end;
    }

    private static List<Bucket> buckets(Map<String, Accumulator> values) {
        return values.entrySet().stream()
                .map(entry -> new Bucket(entry.getKey(), entry.getValue().label, entry.getValue().totals())).toList();
    }

    private static List<Bucket> breakdown(Map<String, Accumulator> values) {
        return buckets(values).stream()
                .sorted(Comparator.<Bucket, BigDecimal>comparing(bucket -> bucket.getTotals().getCostUsd(),
                                Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(Comparator.comparingLong(
                                (Bucket bucket) -> bucket.getTotals().getTurns()).reversed()))
                .toList();
    }

    @RequiredArgsConstructor
    private static final class Accumulator {
        private final String label;
        private long turns;
        private long unpriced;
        private long input;
        private long cached;
        private long output;
        private BigDecimal estimated;
        private BigDecimal reported;
        private BigDecimal billed;
        private BigDecimal subscription;

        private void add(Entry entry, BigDecimal amount) {
            turns++;
            input += entry.getInputTokens();
            cached += entry.getCachedInputTokens();
            output += entry.getOutputTokens();
            if (amount == null) {
                unpriced++;
                return;
            }
            if (entry.getReportedUsd() == null) {
                estimated = sum(estimated, amount);
            } else {
                reported = sum(reported, amount);
                if ("metered".equals(entry.getBillingKind())) {
                    billed = sum(billed, amount);
                }
            }
            if ("subscription".equals(entry.getBillingKind())) {
                subscription = sum(subscription, amount);
            }
        }

        private Totals totals() {
            return new Totals(turns, unpriced, input, cached, output, sum(estimated, reported), estimated,
                    reported, billed, subscription);
        }
    }

    private static BigDecimal sum(BigDecimal left, BigDecimal right) {
        return left == null ? right : right == null ? left : left.add(right);
    }
}
