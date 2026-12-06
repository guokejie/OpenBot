package com.openbot.chat.domain;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@AllArgsConstructor
public final class AgentTurnRecord {

    private String id;
    private String threadId;
    private String status;
    private String nativeSessionId;
    private String promptText;
    private String retryOf;
    private String answerText;
    private String error;
    private long createdAt;
    private long updatedAt;
}
