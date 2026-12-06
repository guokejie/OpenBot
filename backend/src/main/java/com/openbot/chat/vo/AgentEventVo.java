package com.openbot.chat.vo;

import java.util.Map;

import com.openbot.chat.domain.AgentEventRecord;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class AgentEventVo {

    private final long id;
    private final String turnId;
    private final String type;
    private final Map<String, Object> data;
    private final long createdAt;

    public static AgentEventVo from(AgentEventRecord event) {
        return new AgentEventVo(
                event.getId(),
                event.getTurnId(),
                event.getType(),
                event.getData(),
                event.getCreatedAt()
        );
    }
}
