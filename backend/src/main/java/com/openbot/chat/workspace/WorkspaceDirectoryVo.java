package com.openbot.chat.workspace;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class WorkspaceDirectoryVo {

    private final String path;
    private final List<WorkspaceEntryVo> entries;
}
