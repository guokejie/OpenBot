package com.openbot.ai.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class AiProviderDto {

    private final String id;
    private final String name;
    private final boolean installed;
    private final Boolean authenticated;
    private final String state;
    private final String version;
    private final String accountLabel;
    private final String reason;
    private final List<AiModelDto> models;
    private final String defaultModel;
    private final String modelsSource;
    private final String authMethod;
    private final boolean canSignIn;
    private final boolean canSignOut;
}
