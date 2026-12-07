package com.openbot.schedule.domain;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public final class ScheduledTaskRecord {

    private String id;
    private String botId;
    private String name;
    private String prompt;
    private String workspacePath;
    private String resultThreadId;
    private String kind;
    private String runAt;
    private String timeOfDay;
    private Integer weekday;
    private String cronExpression;
    private String eventType;
    private String payloadFilter;
    private String triggerToken;
    private String timezone;
    private boolean enabled;
    private Long nextRunAt;
    private Long lastRunAt;
    private long createdAt;
    private long updatedAt;

    public ScheduledTaskRecord(
            String id,
            String botId,
            String name,
            String prompt,
            String workspacePath,
            String kind,
            String timeOfDay,
            Integer weekday,
            String cronExpression,
            String timezone,
            boolean enabled,
            Long nextRunAt,
            Long lastRunAt,
            long createdAt,
            long updatedAt
    ) {
        this(
                id, botId, name, prompt, workspacePath, kind, null, timeOfDay, weekday, cronExpression,
                null, null, null, timezone, enabled, nextRunAt, lastRunAt, createdAt, updatedAt
        );
    }

    public ScheduledTaskRecord(
            String id,
            String botId,
            String name,
            String prompt,
            String workspacePath,
            String kind,
            String runAt,
            String timeOfDay,
            Integer weekday,
            String cronExpression,
            String eventType,
            String payloadFilter,
            String triggerToken,
            String timezone,
            boolean enabled,
            Long nextRunAt,
            Long lastRunAt,
            long createdAt,
            long updatedAt
    ) {
        this.id = id;
        this.botId = botId;
        this.name = name;
        this.prompt = prompt;
        this.workspacePath = workspacePath;
        this.kind = kind;
        this.runAt = runAt;
        this.timeOfDay = timeOfDay;
        this.weekday = weekday;
        this.cronExpression = cronExpression;
        this.eventType = eventType;
        this.payloadFilter = payloadFilter;
        this.triggerToken = triggerToken;
        this.timezone = timezone;
        this.enabled = enabled;
        this.nextRunAt = nextRunAt;
        this.lastRunAt = lastRunAt;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }
}
