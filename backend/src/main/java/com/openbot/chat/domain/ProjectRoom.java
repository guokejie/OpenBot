package com.openbot.chat.domain;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class ProjectRoom {
    private final String id;
    private final String name;
    private final List<String> memberIds;
    private final String defaultBotId;
    private final String workspacePath;
    private final long revision;
    private final long updatedAt;

    @Getter
    @AllArgsConstructor
    public static final class Request {
        private final String id;
        private final long sequence;
        private final String text;
        private final long createdAt;
        private final List<Step> steps;
    }

    @Getter
    @AllArgsConstructor
    public static final class Step {
        private final String id;
        private final String requestId;
        private final String roomId;
        private final String botId;
        private final String botName;
        private final String avatar;
        private final String color;
        private final String threadId;
        private final String turnId;
        private final String status;
        private final String answer;
        private final String error;
        private final boolean detailAvailable;
    }

    @Getter
    @AllArgsConstructor
    public static final class View {
        private final ProjectRoom room;
        private final List<Request> requests;
        private final Long before;
    }
}
