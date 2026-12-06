package com.openbot.connect.domain;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@AllArgsConstructor
public final class LocalIdentityRecord {

    private String id;
    private String ownerId;
    private String composioUserId;
    private String composioSessionId;
    private String composioMcpUrl;
    private String composioMcpType;
    private long createdAt;
    private long updatedAt;

    public boolean hasSession() {
        return composioSessionId != null && !composioSessionId.isBlank()
                && composioMcpUrl != null && !composioMcpUrl.isBlank();
    }
}
