package com.openbot.bot.dto;

import java.util.Map;

import com.openbot.common.validation.Utf8Size;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public final class CreateBotDto {

    @NotBlank(message = "Bot 名称不能为空")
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

    private Boolean connectedAppsEnabled;

    @Size(max = 20, message = "连接器权限数量过多")
    private Map<
            @Pattern(regexp = "^(github|gmail)$", message = "不支持这个连接器权限")
            String,
            @NotNull(message = "连接器权限值不能为 null")
            @Pattern(regexp = "^(read|write)$", message = "连接器权限必须是 read 或 write")
            String> connectorScopes;
}
