package com.openbot.schedule.vo;

import com.openbot.schedule.domain.ScheduleRunRecord;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class ScheduleRunVo {

    private final String id;
    private final String scheduleId;
    private final String botId;
    private final String threadId;
    private final String turnId;
    private final String status;
    private final String triggerSource;
    private final String triggerPayload;
    private final String deliveryId;
    private final long scheduledFor;
    private final long startedAt;
    private final Long finishedAt;
    private final String error;

    public static ScheduleRunVo from(ScheduleRunRecord run) {
        return new ScheduleRunVo(
                run.getId(),
                run.getScheduleId(),
                run.getBotId(),
                run.getThreadId(),
                run.getTurnId(),
                run.getStatus(),
                run.getTriggerSource(),
                run.getTriggerPayload(),
                run.getDeliveryId(),
                run.getScheduledFor(),
                run.getStartedAt(),
                run.getFinishedAt(),
                run.getError()
        );
    }
}
