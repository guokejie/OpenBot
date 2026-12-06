package com.openbot.chat.domain;

import java.util.Map;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class AgentEventRecord {

    private long id;
    private String turnId;
    private String threadId;
    private String type;
    private Map<String, Object> data;
    private long createdAt;
}
