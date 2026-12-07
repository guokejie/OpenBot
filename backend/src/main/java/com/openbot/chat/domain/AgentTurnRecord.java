package com.openbot.chat.domain;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@AllArgsConstructor
public final class AgentTurnRecord {

    public static final String INTERRUPTION_MESSAGE = "OpenBot 服务重启，上一条回复已中断";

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
    private String userMessageId;
    private String workspacePath;
    private String outputPath;
    private boolean unattended;
    private String delegationSourceTurnId;

    public AgentTurnRecord(
            String id, String threadId, String status, String nativeSessionId, String promptText,
            String retryOf, String answerText, String error, long createdAt, long updatedAt
    ) {
        this(id, threadId, status, nativeSessionId, promptText, retryOf, answerText, error,
                createdAt, updatedAt, null, null, null, false, null);
    }
}
