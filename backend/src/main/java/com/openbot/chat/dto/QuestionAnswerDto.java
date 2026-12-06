package com.openbot.chat.dto;

import java.util.Map;

import com.openbot.chat.domain.AgentQuestion;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public final class QuestionAnswerDto {

    @NotBlank(message = "追问 ID 不能为空")
    @Size(max = 128, message = "追问 ID 过长")
    private String requestId;

    @NotEmpty(message = "请先填写答案")
    @Size(max = AgentQuestion.MAX_QUESTIONS, message = "答案数量过多")
    private Map<@NotBlank @Size(max = 128) String, @NotBlank @Size(max = AgentQuestion.MAX_ANSWER_LENGTH) String> answers;
}
