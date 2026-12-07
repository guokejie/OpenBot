package com.openbot.schedule.domain;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public final class ScheduleRunRecord {

    private String resultThreadId;

    private String id;
    private String scheduleId;
    private String botId;
    private String threadId;
    private String turnId;
    private String status;
    private String triggerSource;
    private String triggerPayload;
    private String deliveryId;
    private long scheduledFor;
    private long startedAt;
    private Long finishedAt;
    private String error;

    public ScheduleRunRecord(
            String id,
            String scheduleId,
            String botId,
            String threadId,
            String turnId,
            String status,
            long scheduledFor,
            long startedAt,
            Long finishedAt,
            String error
    ) {
        this(
                id, scheduleId, botId, threadId, turnId, status, "schedule", null, null,
                scheduledFor, startedAt, finishedAt, error
        );
    }

    public ScheduleRunRecord(
            String id,
            String scheduleId,
            String botId,
            String threadId,
            String turnId,
            String status,
            String triggerSource,
            String triggerPayload,
            String deliveryId,
            long scheduledFor,
            long startedAt,
            Long finishedAt,
            String error
    ) {
        this.id = id;
        this.scheduleId = scheduleId;
        this.botId = botId;
        this.threadId = threadId;
        this.turnId = turnId;
        this.status = status;
        this.triggerSource = triggerSource;
        this.triggerPayload = triggerPayload;
        this.deliveryId = deliveryId;
        this.scheduledFor = scheduledFor;
        this.startedAt = startedAt;
        this.finishedAt = finishedAt;
        this.error = error;
    }
}
