package com.openbot.schedule.controller;

import java.util.List;

import com.openbot.common.ApiResponse;
import com.openbot.schedule.service.ScheduledTaskService;
import com.openbot.schedule.vo.AutomationInboxItem;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/automation-inbox")
public class AutomationInboxController {

    private final ScheduledTaskService scheduledTaskService;

    public AutomationInboxController(ScheduledTaskService scheduledTaskService) {
        this.scheduledTaskService = scheduledTaskService;
    }

    @GetMapping
    public ApiResponse<List<AutomationInboxItem>> list() {
        return ApiResponse.success(scheduledTaskService.inbox());
    }

    @PostMapping("/{runId}/dismiss")
    public ApiResponse<Boolean> dismiss(@PathVariable String runId) {
        scheduledTaskService.dismissFailure(runId);
        return ApiResponse.success(true);
    }
}
