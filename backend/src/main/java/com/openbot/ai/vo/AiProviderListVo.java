package com.openbot.ai.vo;

import java.util.List;

import com.openbot.ai.dto.AiProviderListDto;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class AiProviderListVo {

    private final List<AiProviderVo> providers;
    private final String checkedAt;

    public static AiProviderListVo from(AiProviderListDto list) {
        return new AiProviderListVo(
                list.getProviders().stream().map(AiProviderVo::from).toList(),
                list.getCheckedAt().toString()
        );
    }
}
