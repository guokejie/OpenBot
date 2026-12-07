package com.openbot.bot.vo;

import java.util.Map;

import com.openbot.bot.domain.BotRecord;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class BotVo {

    private final String id;
    private final String name;
    private final String description;
    private final String soul;
    private final String avatar;
    private final String color;
    private final String aiProviderId;
    private final String aiModel;
    private final boolean pinned;
    private final boolean coordinator;
    private final boolean connectedAppsEnabled;
    private final Map<String, String> connectorScopes;
    private final long createdAt;
    private final long updatedAt;

    public static BotVo from(BotRecord bot) {
        return new BotVo(
                bot.getId(),
                bot.getName(),
                bot.getDescription(),
                bot.getSoul(),
                bot.getAvatar(),
                bot.getColor(),
                bot.getAiProviderId(),
                bot.getAiModel(),
                bot.isPinned(),
                bot.isCoordinator(),
                bot.isConnectedAppsEnabled(),
                Map.copyOf(bot.getConnectorScopes()),
                bot.getCreatedAt(),
                bot.getUpdatedAt()
        );
    }
}
