package com.openbot.schedule.controller;

import com.openbot.common.ApiResponse;
import com.openbot.schedule.service.ScheduledTaskService;
import com.openbot.schedule.vo.AutomationTriggerResult;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AutomationTriggerController {

    private final ScheduledTaskService automations;

    public AutomationTriggerController(ScheduledTaskService automations) {
        this.automations = automations;
    }

    @PostMapping("/api/automation-triggers/{token}")
    public ResponseEntity<ApiResponse<AutomationTriggerResult>> receive(
            @PathVariable String token,
            @RequestHeader(name = "X-OpenBot-Event", required = false) String openBotEvent,
            @RequestHeader(name = "X-GitHub-Event", required = false) String githubEvent,
            @RequestHeader(name = "X-GitLab-Event", required = false) String gitlabEvent,
            @RequestHeader(name = "X-Event-Key", required = false) String eventKey,
            @RequestHeader(name = "X-OpenBot-Delivery", required = false) String openBotDelivery,
            @RequestHeader(name = "X-GitHub-Delivery", required = false) String githubDelivery,
            @RequestBody(required = false) String payload
    ) {
        String eventType = first(openBotEvent, githubEvent, gitlabEvent, eventKey);
        String deliveryId = first(openBotDelivery, githubDelivery);
        AutomationTriggerResult result = automations.trigger(token, eventType, payload, deliveryId);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(ApiResponse.success(result));
    }

    private static String first(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }
}
