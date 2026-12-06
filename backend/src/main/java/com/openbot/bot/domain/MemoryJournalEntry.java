package com.openbot.bot.domain;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public final class MemoryJournalEntry {

    private String id;
    private String path;
    private String action;
    private String actor;
    private String before;
    private String after;
    private long createdAt;

    public MemoryJournalEntry(
            String id,
            String path,
            String action,
            String actor,
            String before,
            String after,
            long createdAt
    ) {
        this.id = id;
        this.path = path;
        this.action = action;
        this.actor = actor;
        this.before = before;
        this.after = after;
        this.createdAt = createdAt;
    }
}
