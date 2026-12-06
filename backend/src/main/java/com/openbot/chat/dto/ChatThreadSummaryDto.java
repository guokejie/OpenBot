package com.openbot.chat.dto;

import com.openbot.chat.domain.AgentTurnRecord;
import com.openbot.chat.domain.ChatThreadRecord;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class ChatThreadSummaryDto {

    private final ChatThreadRecord thread;
    private final AgentTurnRecord activeTurn;
}
