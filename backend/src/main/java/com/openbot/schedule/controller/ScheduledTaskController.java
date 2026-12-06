package com.openbot.schedule.controller;

import java.util.List;

import com.openbot.common.ApiResponse;
import com.openbot.schedule.dto.ScheduledTaskDto;
import com.openbot.schedule.service.ScheduledTaskService;
import com.openbot.schedule.vo.ScheduleRunVo;
import com.openbot.schedule.vo.ScheduledTaskVo;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({"/api/bots/{botId}/automations", "/api/bots/{botId}/schedules"})
public class ScheduledTaskController {

    private final ScheduledTaskService schedules;

    public ScheduledTaskController(ScheduledTaskService schedules) {
        this.schedules = schedules;
    }

    @GetMapping
    public ApiResponse<List<ScheduledTaskVo>> list(@PathVariable String botId) {
        return ApiResponse.success(schedules.list(botId));
    }

    @PostMapping
    public ApiResponse<ScheduledTaskVo> create(
            @PathVariable String botId,
            @Valid @RequestBody ScheduledTaskDto body
    ) {
        return ApiResponse.success(schedules.create(botId, body));
    }

    @PutMapping("/{id}")
    public ApiResponse<ScheduledTaskVo> update(
            @PathVariable String botId,
            @PathVariable String id,
            @Valid @RequestBody ScheduledTaskDto body
    ) {
        return ApiResponse.success(schedules.update(botId, id, body));
    }

    @PatchMapping("/{id}/enabled")
    public ApiResponse<ScheduledTaskVo> enabled(
            @PathVariable String botId,
            @PathVariable String id,
            @Valid @RequestBody Enabled body
    ) {
        return ApiResponse.success(schedules.setEnabled(botId, id, body.getEnabled()));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Boolean> delete(@PathVariable String botId, @PathVariable String id) {
        schedules.delete(botId, id);
        return ApiResponse.success(true);
    }

    @PostMapping("/{id}/run")
    public ApiResponse<ScheduleRunVo> run(@PathVariable String botId, @PathVariable String id) {
        return ApiResponse.success(schedules.runNow(botId, id));
    }

    @GetMapping("/{id}/runs")
    public ApiResponse<List<ScheduleRunVo>> runs(@PathVariable String botId, @PathVariable String id) {
        return ApiResponse.success(schedules.runs(botId, id));
    }

    @Getter
    @Setter
    public static final class Enabled {

        @NotNull(message = "请提供自动化开关状态")
        private Boolean enabled;
    }
}
