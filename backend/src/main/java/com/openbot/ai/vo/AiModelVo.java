package com.openbot.ai.vo;

import com.openbot.ai.dto.AiModelDto;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class AiModelVo {

    private final String id;
    private final String label;

    public static AiModelVo from(AiModelDto model) {
        return new AiModelVo(model.getId(), model.getLabel());
    }
}
