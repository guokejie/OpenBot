package com.openbot.bot.dto;

import java.util.Map;

import com.openbot.common.validation.Utf8Size;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
public final class UpdateBotDto {

    @Size(max = 40, message = "Bot 名称不能超过 40 个字符")
    private String name;

    @Size(max = 500, message = "Bot 介绍不能超过 500 个字符")
    private String description;

    @Utf8Size(max = 24_000, message = "Bot 指令不能超过 24000 字节")
    private String soul;

    @Size(max = 16, message = "Bot 头像不能超过 16 个字符")
    private String avatar;

    @Pattern(regexp = "^(?:#[0-9a-fA-F]{6})?$", message = "Bot 颜色必须是六位十六进制颜色")
    private String color;

    @Size(max = 100, message = "AI 提供方 ID 过长")
    private String aiProviderId;

    @Size(max = 100, message = "AI 模型 ID 过长")
    private String aiModel;
    private Boolean pinned;
    private Boolean connectedAppsEnabled;

    @Size(max = 20, message = "连接器权限数量过多")
    private Map<
            @Pattern(regexp = "^(github|gmail)$", message = "不支持这个连接器权限")
            String,
            @NotNull(message = "连接器权限值不能为 null")
            @Pattern(regexp = "^(read|write)$", message = "连接器权限必须是 read 或 write")
            String> connectorScopes;

    private boolean nameSpecified;
    private boolean descriptionSpecified;
    private boolean soulSpecified;
    private boolean avatarSpecified;
    private boolean colorSpecified;
    private boolean modelSpecified;
    private boolean pinnedSpecified;
    private boolean connectedAppsEnabledSpecified;
    private boolean connectorScopesSpecified;

    public void setName(String name) {
        this.name = name;
        this.nameSpecified = true;
    }

    public void setDescription(String description) {
        this.description = description;
        this.descriptionSpecified = true;
    }

    public void setSoul(String soul) {
        this.soul = soul;
        this.soulSpecified = true;
    }

    public void setAvatar(String avatar) {
        this.avatar = avatar;
        this.avatarSpecified = true;
    }

    public void setColor(String color) {
        this.color = color;
        this.colorSpecified = true;
    }

    public void setAiProviderId(String aiProviderId) {
        this.aiProviderId = aiProviderId;
        this.modelSpecified = true;
    }

    public void setAiModel(String aiModel) {
        this.aiModel = aiModel;
        this.modelSpecified = true;
    }

    public void setPinned(Boolean pinned) {
        this.pinned = pinned;
        this.pinnedSpecified = true;
    }

    public void setConnectedAppsEnabled(Boolean connectedAppsEnabled) {
        this.connectedAppsEnabled = connectedAppsEnabled;
        this.connectedAppsEnabledSpecified = true;
    }

    public void setConnectorScopes(Map<String, String> connectorScopes) {
        this.connectorScopes = connectorScopes;
        this.connectorScopesSpecified = true;
    }
}
