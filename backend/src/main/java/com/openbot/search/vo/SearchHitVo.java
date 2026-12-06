package com.openbot.search.vo;

import com.openbot.search.domain.SearchHit;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class SearchHitVo {

    private final String type;
    private final String botId;
    private final String botName;
    private final String threadId;
    private final String threadTitle;
    private final String messageId;
    private final String title;
    private final String snippet;
    private final long createdAt;

    public static SearchHitVo from(SearchHit hit) {
        return new SearchHitVo(
                hit.getType(),
                hit.getBotId(),
                hit.getBotName(),
                hit.getThreadId(),
                hit.getThreadTitle(),
                hit.getMessageId(),
                hit.getTitle(),
                hit.getSnippet(),
                hit.getCreatedAt()
        );
    }
}
