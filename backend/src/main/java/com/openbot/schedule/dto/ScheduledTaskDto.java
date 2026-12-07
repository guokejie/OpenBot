package com.openbot.schedule.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;
import lombok.AccessLevel;

@Getter
@Setter
public final class ScheduledTaskDto {

    @NotBlank(message = "任务名称不能为空")
    @Size(max = 80, message = "任务名称不能超过 80 个字符")
    private String name;

    @NotBlank(message = "任务指令不能为空")
    @Size(max = 20_000, message = "任务指令不能超过 20000 个字符")
    private String prompt;

    private String workspacePath;

    @Size(max = 100, message = "结果会话 ID 过长")
    private String resultThreadId;

    @Setter(AccessLevel.NONE)
    private boolean resultThreadSpecified;

    public void setResultThreadId(String resultThreadId) {
        this.resultThreadId = resultThreadId;
        this.resultThreadSpecified = true;
    }

    @NotBlank(message = "请选择调度方式")
    @Pattern(
            regexp = "^(daily|weekly|cron|once|webhook|event)$",
            message = "触发方式必须是 daily、weekly、cron、once、webhook 或 event"
    )
    private String kind;

    @Pattern(
            regexp = "^$|^\\d{4}-\\d{2}-\\d{2}T(?:[01]\\d|2[0-3]):[0-5]\\d$",
            message = "一次性执行时间必须使用 yyyy-MM-ddTHH:mm"
    )
    private String runAt;

    @Pattern(regexp = "^$|^(?:[01]\\d|2[0-3]):[0-5]\\d$", message = "执行时间必须使用 HH:mm")
    private String timeOfDay;

    @Min(value = 1, message = "星期必须在 1 到 7 之间")
    @Max(value = 7, message = "星期必须在 1 到 7 之间")
    private Integer weekday;

    @Size(max = 120, message = "Cron 表达式过长")
    private String cronExpression;

    @Size(max = 120, message = "事件类型过长")
    private String eventType;

    @Size(max = 4_000, message = "事件过滤条件过长")
    private String payloadFilter;

    @NotBlank(message = "请选择时区")
    @Size(max = 100, message = "时区名称过长")
    private String timezone;

    private Boolean enabled;
}
