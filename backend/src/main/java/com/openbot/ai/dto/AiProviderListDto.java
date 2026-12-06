package com.openbot.ai.dto;

import java.time.Instant;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class AiProviderListDto {

    private final List<AiProviderDto> providers;
    private final Instant checkedAt;
}
