package com.openbot.bot.domain;

import java.util.Map;

import com.openbot.common.validation.Utf8Size;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public final class BotRecord {

    private String id;

    @NotBlank(message = "Bot 名称不能为空")
    @Size(max = 40, message = "Bot 名称不能超过 40 个字符")
    private String name;

    @NotNull(message = "Bot 介绍不能为 null")
    @Size(max = 500, message = "Bot 介绍不能超过 500 个字符")
    private String description;

    @NotNull(message = "Bot 指令不能为 null")
    @Utf8Size(max = 24_000, message = "Bot 指令不能超过 24000 字节")
    private String soul;

    @NotBlank(message = "Bot 头像不能为空")
    @Size(max = 16, message = "Bot 头像不能超过 16 个字符")
    private String avatar;

    @NotBlank(message = "Bot 颜色不能为空")
    @Pattern(regexp = "^#[0-9a-fA-F]{6}$", message = "Bot 颜色必须是六位十六进制颜色")
    private String color;

    @Size(max = 100, message = "AI 提供方 ID 过长")
    private String aiProviderId;

    @Size(max = 100, message = "AI 模型 ID 过长")
    private String aiModel;
    private boolean pinned;
    private boolean coordinator;
    private boolean connectedAppsEnabled;

    @NotNull(message = "连接器权限不能为 null")
    @Size(max = 20, message = "连接器权限数量过多")
    private Map<
            @Pattern(regexp = "^(github|gmail)$", message = "不支持这个连接器权限")
            String,
            @NotNull(message = "连接器权限值不能为 null")
            @Pattern(regexp = "^(read|write)$", message = "连接器权限必须是 read 或 write")
            String> connectorScopes;

    private long createdAt;
    private long updatedAt;

    public BotRecord(
            String id,
            String name,
            String description,
            String soul,
            String avatar,
            String color,
            String aiProviderId,
            String aiModel,
            boolean pinned,
            boolean connectedAppsEnabled,
            Map<String, String> connectorScopes,
            long createdAt,
            long updatedAt
    ) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.avatar = avatar;
        this.color = color;
        this.aiProviderId = aiProviderId;
        this.aiModel = aiModel;
        this.pinned = pinned;
        this.connectedAppsEnabled = connectedAppsEnabled;
        this.connectorScopes = connectorScopes;
        this.soul = soul;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public BotRecord(
            String id,
            String name,
            String description,
            String avatar,
            String color,
            String aiProviderId,
            String aiModel,
            long createdAt,
            long updatedAt
    ) {
        this(id, name, description, "", avatar, color, aiProviderId, aiModel, false,
                false, Map.of(), createdAt, updatedAt);
    }

    public BotRecord(
            String id,
            String name,
            String description,
            String avatar,
            String color,
            String aiProviderId,
            String aiModel,
            boolean pinned,
            long createdAt,
            long updatedAt
    ) {
        this(id, name, description, "", avatar, color, aiProviderId, aiModel, pinned,
                false, Map.of(), createdAt, updatedAt);
    }

    public BotRecord(
            String id,
            String name,
            String description,
            String avatar,
            String color,
            String aiProviderId,
            String aiModel,
            boolean pinned,
            boolean connectedAppsEnabled,
            Map<String, String> connectorScopes,
            long createdAt,
            long updatedAt
    ) {
        this(id, name, description, "", avatar, color, aiProviderId, aiModel, pinned,
                connectedAppsEnabled, connectorScopes, createdAt, updatedAt);
    }
}
