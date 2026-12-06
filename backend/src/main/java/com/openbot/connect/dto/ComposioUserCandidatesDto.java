package com.openbot.connect.dto;

import java.util.Set;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public final class ComposioUserCandidatesDto {

    private final Set<String> userIds;
    private final boolean truncated;
}
