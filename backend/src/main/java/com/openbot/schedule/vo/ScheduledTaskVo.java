package com.openbot.schedule.vo;

import com.openbot.schedule.domain.ScheduledTaskRecord;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class ScheduledTaskVo {

    private final String id;
    private final String botId;
    private final String name;
    private final String prompt;
    private final String workspacePath;
    private final String resultThreadId;
    private final String kind;
    private final String runAt;
    private final String timeOfDay;
    private final Integer weekday;
    private final String cronExpression;
    private final String eventType;
    private final String payloadFilter;
    private final String triggerPath;
    private final String timezone;
    private final boolean enabled;
    private final Long nextRunAt;
    private final Long lastRunAt;
    private final long createdAt;
    private final long updatedAt;

    public static ScheduledTaskVo from(ScheduledTaskRecord task) {
        return new ScheduledTaskVo(
                task.getId(),
                task.getBotId(),
                task.getName(),
                task.getPrompt(),
                task.getWorkspacePath(),
                task.getResultThreadId(),
                task.getKind(),
                task.getRunAt(),
                task.getTimeOfDay(),
                task.getWeekday(),
                task.getCronExpression(),
                task.getEventType(),
                task.getPayloadFilter(),
                task.getTriggerToken() == null
                        ? null
                        : "/api/automation-triggers/" + task.getTriggerToken(),
                task.getTimezone(),
                task.isEnabled(),
                task.getNextRunAt(),
                task.getLastRunAt(),
                task.getCreatedAt(),
                task.getUpdatedAt()
        );
    }
}
