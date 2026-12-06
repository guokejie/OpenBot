package com.openbot.chat.dto;

import java.util.List;

import com.openbot.chat.domain.AgentEventRecord;
import com.openbot.chat.domain.AgentTurnRecord;
import com.openbot.chat.domain.ChatMessageRecord;
import com.openbot.chat.domain.ChatThreadRecord;
import com.openbot.chat.vo.TurnReceiptVo;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class ChatThreadDto {

    private final ChatThreadRecord thread;
    private final List<ChatMessageRecord> messages;
    private final AgentTurnRecord activeTurn;
    private final List<AgentEventRecord> events;
    private final List<TurnReceiptVo> receipts;
    private final long eventCursor;
}
