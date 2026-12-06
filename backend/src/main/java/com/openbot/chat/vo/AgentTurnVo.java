package com.openbot.chat.vo;

import com.openbot.chat.domain.AgentTurnRecord;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class AgentTurnVo {

    private final String id;
    private final String status;
    private final String answerText;
    private final String error;
    private final long createdAt;
    private final long updatedAt;

    public static AgentTurnVo from(AgentTurnRecord turn) {
        return new AgentTurnVo(
                turn.getId(),
                turn.getStatus(),
                turn.getAnswerText(),
                turn.getError(),
                turn.getCreatedAt(),
                turn.getUpdatedAt()
        );
    }
}
