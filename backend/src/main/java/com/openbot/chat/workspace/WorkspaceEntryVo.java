package com.openbot.chat.workspace;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class WorkspaceEntryVo {

    private final String name;
    private final String path;
    private final boolean directory;
    private final long size;
    private final long modifiedAt;
}
