package com.openbot.bot.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.openbot.ai.dto.AiModelDto;
import com.openbot.ai.dto.AiProviderDto;
import com.openbot.ai.dto.AiProviderListDto;
import com.openbot.ai.service.AiProviderService;
import com.openbot.bot.domain.BotException;
import com.openbot.bot.domain.BotRecord;
import com.openbot.bot.dto.CreateBotDto;
import com.openbot.bot.dto.UpdateBotDto;
import com.openbot.bot.repository.BotRepository;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

@Service
public class BotService {

    private final BotRepository bots;
    private final AiProviderService aiProviders;

    public BotService(BotRepository bots, AiProviderService aiProviders) {
        this.bots = bots;
        this.aiProviders = aiProviders;
        aiProviders.onProviderReady(this::fillUnsetBindings);
    }

    public List<BotRecord> list() {
        return bots.findAll();
    }

    public BotRecord get(String id) {
        return bots.find(id)
                .orElseThrow(() -> new BotException(BotException.Reason.NOT_FOUND, "Bot 不存在"));
    }

    public BotRecord create(CreateBotDto body) {
        String name = name(body.getName());
        String description = description(body.getDescription(), "");
        String soul = soul(body.getSoul());
        String avatar = avatar(body.getAvatar());
        String color = color(body.getColor());
        String requestedProvider = trimToNull(body.getAiProviderId());
        String requestedModel = trimToNull(body.getAiModel());
        ModelBinding binding = requestedProvider == null && requestedModel == null
                ? defaultBinding()
                : binding(requestedProvider, requestedModel);
        if (binding == null) {
            binding = new ModelBinding(null, null);
        }
        long now = System.currentTimeMillis();
        return bots.create(new BotRecord(
                UUID.randomUUID().toString(),
                name,
                description,
                soul,
                avatar,
                color,
                binding.providerId(),
                binding.model(),
                false,
                Boolean.TRUE.equals(body.getConnectedAppsEnabled()),
                connectorScopes(body.getConnectorScopes()),
                now,
                now
        ));
    }

    public BotRecord update(String id, UpdateBotDto body) {
        BotRecord current = get(id);
        if (body.isNameSpecified()) current.setName(name(body.getName()));
        if (body.isDescriptionSpecified()) current.setDescription(description(body.getDescription(), ""));
        if (body.isSoulSpecified()) current.setSoul(soul(body.getSoul()));
        if (body.isAvatarSpecified()) current.setAvatar(avatar(body.getAvatar()));
        if (body.isColorSpecified()) current.setColor(color(body.getColor()));
        if (body.isModelSpecified()) {
            ModelBinding binding = binding(body.getAiProviderId(), body.getAiModel());
            current.setAiProviderId(binding.providerId());
            current.setAiModel(binding.model());
        }
        if (body.isPinnedSpecified() && body.getPinned() != null) {
            current.setPinned(body.getPinned());
        }
        if (body.isConnectedAppsEnabledSpecified() && body.getConnectedAppsEnabled() != null) {
            current.setConnectedAppsEnabled(body.getConnectedAppsEnabled());
        }
        if (body.isConnectorScopesSpecified()) {
            current.setConnectorScopes(connectorScopes(body.getConnectorScopes()));
        }
        current.setUpdatedAt(System.currentTimeMillis());
        return bots.update(current);
    }

    public void delete(String id) {
        if (!bots.delete(id)) {
            throw new BotException(BotException.Reason.NOT_FOUND, "Bot 不存在");
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    public void fillOnStartup() {
        fillUnsetBindings();
    }

    public int fillUnsetBindings() {
        ModelBinding defaultBinding = defaultBinding();
        if (defaultBinding == null) {
            return 0;
        }
        int changed = 0;
        for (BotRecord bot : bots.findAll()) {
            if (trimToNull(bot.getAiProviderId()) != null || trimToNull(bot.getAiModel()) != null) {
                continue;
            }
            bot.setAiProviderId(defaultBinding.providerId());
            bot.setAiModel(defaultBinding.model());
            bot.setUpdatedAt(System.currentTimeMillis());
            bots.update(bot);
            changed++;
        }
        return changed;
    }

    private ModelBinding defaultBinding() {
        AiProviderListDto current = aiProviders.describe(false);
        for (AiProviderDto provider : current.getProviders()) {
            if (!"ready".equals(provider.getState()) || provider.getModels().isEmpty()) {
                continue;
            }
            String model = provider.getDefaultModel();
            boolean offered = provider.getModels().stream().anyMatch(candidate -> candidate.getId().equals(model));
            return new ModelBinding(provider.getId(), offered ? model : provider.getModels().getFirst().getId());
        }
        return null;
    }

    private ModelBinding binding(String rawProviderId, String rawModel) {
        String providerId = trimToNull(rawProviderId);
        String model = trimToNull(rawModel);
        if (providerId == null && model == null) {
            return new ModelBinding(null, null);
        }
        if (providerId == null || model == null) {
            throw new BotException(BotException.Reason.BAD_REQUEST,
                    "AI 提供方和模型必须同时设置或同时清除");
        }

        AiProviderListDto current = aiProviders.describe(true);
        AiProviderDto provider = current.getProviders().stream()
                .filter(candidate -> candidate.getId().equals(providerId))
                .findFirst()
                .orElseThrow(() -> new BotException(BotException.Reason.BAD_REQUEST, "未知的 AI 提供方"));
        if (!"ready".equals(provider.getState())) {
            throw new BotException(BotException.Reason.CONFLICT,
                    provider.getReason() == null ? "这个 AI 提供方尚未就绪" : provider.getReason());
        }
        AiModelDto selected = provider.getModels().stream()
                .filter(candidate -> candidate.getId().equals(model))
                .findFirst()
                .orElseThrow(() -> new BotException(BotException.Reason.BAD_REQUEST,
                        "所选模型不属于这个 AI 提供方"));
        return new ModelBinding(providerId, selected.getId());
    }

    private String name(String raw) {
        String value = raw == null ? "" : raw.trim();
        return value;
    }

    private String description(String raw, String fallback) {
        String value = raw == null ? fallback : raw.trim();
        return value;
    }

    private String soul(String raw) {
        return raw == null ? "" : raw;
    }

    private String avatar(String raw) {
        String value = raw == null || raw.isBlank() ? "🤖" : raw.trim();
        return value;
    }

    private String color(String raw) {
        String value = raw == null || raw.isBlank() ? "#e7ebf7" : raw.trim();
        return value;
    }

    private String trimToNull(String raw) {
        String value = raw == null ? "" : raw.trim();
        return value.isEmpty() ? null : value;
    }

    private Map<String, String> connectorScopes(Map<String, String> raw) {
        return raw == null ? Map.of() : Map.copyOf(raw);
    }

    private static final class ModelBinding {

        private final String providerId;
        private final String model;

        private ModelBinding(String providerId, String model) {
            this.providerId = providerId;
            this.model = model;
        }

        private String providerId() {
            return providerId;
        }

        private String model() {
            return model;
        }
    }
}
