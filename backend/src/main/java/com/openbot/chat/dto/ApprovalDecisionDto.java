package com.openbot.chat.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public final class ApprovalDecisionDto {

    @NotBlank(message = "审批请求 ID 不能为空")
    @Size(max = 128, message = "审批请求 ID 过长")
    private String requestId;

    @NotNull(message = "必须选择允许或拒绝")
    private Boolean allow;
}
