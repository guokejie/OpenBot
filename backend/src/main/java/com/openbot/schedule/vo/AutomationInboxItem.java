package com.openbot.schedule.vo;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class AutomationInboxItem {

    private final String id;
    private final String botId;
    private final String botName;
    private final String automationName;
    private final String threadId;
    private final String status;
    private final String error;
    private final long occurredAt;
}
