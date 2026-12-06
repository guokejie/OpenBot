package com.openbot.connect.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class GithubRepositoryDto {

    private final String id;
    private final String fullName;
    private final String description;
    private final boolean privateRepository;
    private final String language;
    private final String defaultBranch;
    private final String htmlUrl;
    private final String updatedAt;
}
