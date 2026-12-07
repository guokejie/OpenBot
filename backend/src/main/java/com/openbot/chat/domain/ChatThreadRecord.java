package com.openbot.chat.domain;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@AllArgsConstructor
public final class ChatThreadRecord {

    private String id;

    @NotBlank(message = "对话所属 Bot 不能为空")
    private String botId;

    @NotBlank(message = "对话标题不能为空")
    @Size(max = 80, message = "对话标题不能超过 80 个字符")
    private String title;

    private String nativeSessionId;

    @Size(max = 2_048, message = "工作目录路径过长")
    private String workspacePath;
    private boolean archived;
    private long createdAt;
    private long updatedAt;

    private String modelId;

    public ChatThreadRecord(String id, String botId, String title, String nativeSessionId, String workspacePath,
                            boolean archived, long createdAt, long updatedAt) {
        this(id, botId, title, nativeSessionId, workspacePath, archived, createdAt, updatedAt, null);
    }
}
