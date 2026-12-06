package com.openbot.chat.vo;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class TurnDiagnosticsVo {

    private final TurnReceiptVo receipt;
    private final List<AgentEventVo> events;
}
