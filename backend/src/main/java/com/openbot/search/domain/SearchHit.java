package com.openbot.search.domain;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class SearchHit {

    private final String type;
    private final String botId;
    private final String botName;
    private final String threadId;
    private final String threadTitle;
    private final String messageId;
    private final String title;
    private final String snippet;
    private final long createdAt;
}
