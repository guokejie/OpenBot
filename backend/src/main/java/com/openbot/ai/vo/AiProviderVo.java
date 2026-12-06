package com.openbot.ai.vo;

import java.util.List;

import com.openbot.ai.dto.AiProviderDto;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class AiProviderVo {

    private final String id;
    private final String name;
    private final boolean installed;
    private final Boolean authenticated;
    private final String state;
    private final String version;
    private final String accountLabel;
    private final String reason;
    private final List<AiModelVo> models;
    private final String defaultModel;
    private final String modelsSource;
    private final String authMethod;
    private final boolean canSignIn;
    private final boolean canSignOut;

    public static AiProviderVo from(AiProviderDto provider) {
        return new AiProviderVo(
                provider.getId(),
                provider.getName(),
                provider.isInstalled(),
                provider.getAuthenticated(),
                provider.getState(),
                provider.getVersion(),
                provider.getAccountLabel(),
                provider.getReason(),
                provider.getModels().stream().map(AiModelVo::from).toList(),
                provider.getDefaultModel(),
                provider.getModelsSource(),
                provider.getAuthMethod(),
                provider.isCanSignIn(),
                provider.isCanSignOut()
        );
    }
}
