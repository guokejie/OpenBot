package com.openbot.chat.workspace;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class WorkspaceFileVo {

    private final String path;
    private final String content;
    private final boolean binary;
    private final boolean truncated;
    private final long size;
}
