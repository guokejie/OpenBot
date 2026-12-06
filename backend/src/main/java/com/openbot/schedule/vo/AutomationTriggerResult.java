package com.openbot.schedule.vo;

public record AutomationTriggerResult(
        String outcome,
        String message,
        ScheduleRunVo run
) {

    public static AutomationTriggerResult accepted(String outcome, String message, ScheduleRunVo run) {
        return new AutomationTriggerResult(outcome, message, run);
    }

    public static AutomationTriggerResult ignored(String message) {
        return new AutomationTriggerResult("ignored", message, null);
    }

    public static AutomationTriggerResult duplicate(String message, ScheduleRunVo run) {
        return new AutomationTriggerResult("duplicate", message, run);
    }
}
