package com.openbot.connect.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public final class GithubTokenDto {

    @NotBlank(message = "GitHub Token 不能为空")
    @Size(max = 4_096, message = "GitHub Token 过长")
    private String token;
}
