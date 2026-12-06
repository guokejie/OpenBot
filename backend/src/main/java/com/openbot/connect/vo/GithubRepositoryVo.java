package com.openbot.connect.vo;

import com.openbot.connect.dto.GithubRepositoryDto;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public final class GithubRepositoryVo {

    private final String id;
    private final String fullName;
    private final String description;
    private final boolean privateRepository;
    private final String language;
    private final String defaultBranch;
    private final String htmlUrl;
    private final String updatedAt;

    public static GithubRepositoryVo from(GithubRepositoryDto repository) {
        return new GithubRepositoryVo(repository.getId(), repository.getFullName(),
                repository.getDescription(), repository.isPrivateRepository(), repository.getLanguage(),
                repository.getDefaultBranch(), repository.getHtmlUrl(), repository.getUpdatedAt());
    }
}
