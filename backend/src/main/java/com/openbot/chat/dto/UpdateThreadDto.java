package com.openbot.chat.dto;

import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public final class UpdateThreadDto {

    @Size(max = 80, message = "对话标题不能超过 80 个字符")
    private String title;

    @Size(max = 2_048, message = "工作目录路径过长")
    private String workspacePath;
    private Boolean archived;

    public boolean isTitleSpecified() {
        return title != null;
    }

    public boolean isWorkspacePathSpecified() {
        return workspacePath != null;
    }

    public boolean isArchivedSpecified() {
        return archived != null;
    }
}
