package com.openbot.chat.vo;

import java.math.BigDecimal;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class SpendingVo {

    private final String from;
    private final String through;
    private final String timezone;
    private final Totals totals;
    private final List<Bucket> daily;
    private final List<Bucket> bots;
    private final List<Bucket> models;
    private final List<Bucket> engines;
    private final List<Bucket> origins;

    @Getter
    @AllArgsConstructor
    public static final class Bucket {
        private final String key;
        private final String label;
        private final Totals totals;
    }

    @Getter
    @AllArgsConstructor
    public static final class Totals {
        private final long turns;
        private final long unpricedTurns;
        private final long inputTokens;
        private final long cachedInputTokens;
        private final long outputTokens;
        private final BigDecimal costUsd;
        private final BigDecimal estimatedUsd;
        private final BigDecimal reportedUsd;
        private final BigDecimal billedUsd;
        private final BigDecimal subscriptionUsd;
    }

    @Getter
    @AllArgsConstructor
    public static final class RunPage {
        private final List<Run> runs;
        private final boolean hasMore;
    }

    @Getter
    @AllArgsConstructor
    public static final class Run {
        private final String turnId;
        private final String threadId;
        private final String botId;
        private final String botName;
        private final String modelId;
        private final String providerId;
        private final String origin;
        private final String outcome;
        private final long startedAt;
        private final Long finishedAt;
        private final long inputTokens;
        private final long cachedInputTokens;
        private final long outputTokens;
        private final BigDecimal costUsd;
        private final String costSource;
        private final String billingKind;
        private final boolean traceAvailable;
    }
}
