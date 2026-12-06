package com.openbot.chat.vo;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class TurnReceiptVo {

    private final String id;
    private final String status;
    private final String prompt;
    private final String error;
    private final String failureKind;
    private final String retryOf;
    private final String workspacePath;
    private final List<String> externalActivity;
    private final long createdAt;
    private final long updatedAt;
    private final long durationMs;
    private final int toolCount;
    private final int failedToolCount;
    private final List<FileChange> files;
    private final List<Artifact> artifacts;
    private final Usage usage;

    @Getter
    @AllArgsConstructor
    public static final class FileChange {

        private final String path;
        private final String kind;
        private final String diff;
        private final int additions;
        private final int deletions;
    }

    @Getter
    @AllArgsConstructor
    public static final class Artifact {

        private final String name;
        private final long size;
    }

    @Getter
    @AllArgsConstructor
    public static final class Usage {

        private final long inputTokens;
        private final long outputTokens;
        private final long cachedInputTokens;
        private final boolean reported;
    }
}
