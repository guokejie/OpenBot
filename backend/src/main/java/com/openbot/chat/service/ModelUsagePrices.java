package com.openbot.chat.service;

import java.math.BigDecimal;
import java.util.Map;

import com.openbot.chat.repository.UsageRepository.Entry;
import lombok.AllArgsConstructor;

final class ModelUsagePrices {

    // USD per million text tokens at Standard, short-context rates.
    // https://developers.openai.com/api/docs/pricing?latest-pricing=standard&latest-pricing-expanded=true
    private static final Map<String, Rate> RATES = Map.ofEntries(
            Map.entry("gpt-6.2-astra", new Rate(8, 0.40, 40)),
            Map.entry("gpt-6.2-sol", new Rate(2, 0.10, 10)),
            Map.entry("gpt-6.1-sol", new Rate(2, 0.10, 10)),
            Map.entry("gpt-6.1-terra", new Rate(1, 0.05, 5)),
            Map.entry("gpt-6-astra", new Rate(10, 1, 50)),
            Map.entry("gpt-6-sol", new Rate(2, 0.20, 10)),
            Map.entry("gpt-6-luna", new Rate(0.10, 0.01, 0.50)),
            Map.entry("gpt-5.6-sol", new Rate(5, 0.50, 30)),
            Map.entry("gpt-5.6-terra", new Rate(2, 0.20, 12)),
            Map.entry("gpt-5.6-luna", new Rate(0.20, 0.02, 1.20)),
            Map.entry("gpt-5.5", new Rate(5, 0.50, 30)),
            Map.entry("gpt-5.4", new Rate(2.50, 0.25, 15))
    );

    private ModelUsagePrices() {
    }

    static BigDecimal estimate(Entry entry) {
        if (entry.getModelId() == null) {
            return null;
        }
        String model = entry.getModelId().replaceFirst("-\\d{4}-\\d{2}-\\d{2}$", "");
        Rate rate = RATES.get(model);
        if (rate == null) {
            return null;
        }
        long cached = entry.getCachedInputTokens();
        return amount(rate.input, entry.getInputTokens() - cached)
                .add(amount(rate.cached, cached))
                .add(amount(rate.output, entry.getOutputTokens()))
                .movePointLeft(6);
    }

    private static BigDecimal amount(double rate, long tokens) {
        return BigDecimal.valueOf(rate).multiply(BigDecimal.valueOf(tokens));
    }

    @AllArgsConstructor
    private static final class Rate {
        private final double input;
        private final double cached;
        private final double output;
    }
}
