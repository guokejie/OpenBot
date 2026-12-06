package com.openbot.chat.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public final class SendMessageDto {

    @NotBlank(message = "消息不能为空")
    @Size(max = 20_000, message = "消息不能超过 20000 个字符")
    private String text;
}
