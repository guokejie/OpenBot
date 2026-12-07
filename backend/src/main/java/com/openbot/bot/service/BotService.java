package com.openbot.bot.service;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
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
import com.openbot.bot.repository.BotMemoryStore;
import com.openbot.bot.repository.BotRepository;
import com.openbot.chat.repository.ChatRepository;
import com.openbot.common.persistence.SqliteConnections;
import com.openbot.schedule.repository.ScheduledTaskRepository;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

@Service
public class BotService {

    private static final String DEFAULT_AVATAR = "🤖";
    private static final String DEFAULT_COLOR = "#e7ebf7";

    private final String databaseUrl;
    private final BotRepository botRepository;
    private final AiProviderService aiProviders;
    private final ChatRepository chats;
    private final ScheduledTaskRepository schedules;
    private final BotMemoryStore memory;

    public BotService(
            @Value("${openbot.database-file:${user.home}/.openbot/openbot.db}") String databaseFile,
            BotRepository botRepository,
            AiProviderService aiProviders,
            ChatRepository chats,
            ScheduledTaskRepository schedules,
            BotMemoryStore memory
    ) {
        this.databaseUrl = "jdbc:sqlite:" + Path.of(databaseFile).toAbsolutePath().normalize();
        this.botRepository = botRepository;
        this.aiProviders = aiProviders;
        this.chats = chats;
        this.schedules = schedules;
        this.memory = memory;
        aiProviders.onProviderReady(this::fillUnsetBindings);
    }

    public List<BotRecord> list() {
        return botRepository.findAll();
    }

    public BotRecord get(String id) {
        return botRepository.find(id)
                .orElseThrow(() -> new BotException(BotException.Reason.NOT_FOUND, "Bot 不存在"));
    }

    public BotRecord create(CreateBotDto body) {
        String name = StringUtils.trimToEmpty(body.getName());
        String description = StringUtils.trimToEmpty(body.getDescription());
        String soul = StringUtils.defaultString(body.getSoul());
        String avatar = StringUtils.defaultIfBlank(body.getAvatar(), DEFAULT_AVATAR).trim();
        String color = StringUtils.defaultIfBlank(body.getColor(), DEFAULT_COLOR).trim();
        String requestedProvider = StringUtils.trimToNull(body.getAiProviderId());
        String requestedModel = StringUtils.trimToNull(body.getAiModel());
        ModelBinding binding = requestedProvider == null && requestedModel == null
                ? defaultBinding()
                : binding(requestedProvider, requestedModel);
        if (binding == null) {
            binding = new ModelBinding(null, null);
        }
        long now = System.currentTimeMillis();
        return botRepository.create(new BotRecord(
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
        if (body.isNameSpecified()) current.setName(StringUtils.trimToEmpty(body.getName()));
        if (body.isDescriptionSpecified()) current.setDescription(StringUtils.trimToEmpty(body.getDescription()));
        if (body.isSoulSpecified()) current.setSoul(StringUtils.defaultString(body.getSoul()));
        if (body.isAvatarSpecified()) {
            current.setAvatar(StringUtils.defaultIfBlank(body.getAvatar(), DEFAULT_AVATAR).trim());
        }
        if (body.isColorSpecified()) {
            current.setColor(StringUtils.defaultIfBlank(body.getColor(), DEFAULT_COLOR).trim());
        }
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
        return botRepository.update(current);
    }

    public List<BotRecord> setCoordinator(String botId, boolean enabled) {
        botRepository.setCoordinator(botId, enabled);
        return list();
    }

    public void delete(String botId) {
        deleteDatabaseRecords(botId);
        memory.delete(botId);
        botRepository.completeMemoryDeletion(botId);
    }

    private void deleteDatabaseRecords(String botId) {
        try (Connection connection = SqliteConnections.open(databaseUrl)) {
            connection.setAutoCommit(false);
            try {
                if (botRepository.delete(connection, botId)) {
                    schedules.deleteForBot(connection, botId);
                    chats.deleteForBot(connection, botId);
                    botRepository.queueMemoryDeletion(connection, botId);
                } else if (!botRepository.hasPendingMemoryDeletion(connection, botId)) {
                    throw new BotException(BotException.Reason.NOT_FOUND, "Bot 不存在");
                }
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    exception.addSuppressed(rollbackFailure);
                }
                throw exception;
            }
        } catch (SQLException exception) {
            BotException failure = new BotException(BotException.Reason.INTERNAL, "无法删除 Bot：" + exception.getMessage());
            failure.initCause(exception);
            throw failure;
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
        for (BotRecord bot : botRepository.findAll()) {
            if (StringUtils.trimToNull(bot.getAiProviderId()) != null
                    || StringUtils.trimToNull(bot.getAiModel()) != null) {
                continue;
            }
            bot.setAiProviderId(defaultBinding.providerId());
            bot.setAiModel(defaultBinding.model());
            bot.setUpdatedAt(System.currentTimeMillis());
            botRepository.update(bot);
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
        String providerId = StringUtils.trimToNull(rawProviderId);
        String model = StringUtils.trimToNull(rawModel);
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
