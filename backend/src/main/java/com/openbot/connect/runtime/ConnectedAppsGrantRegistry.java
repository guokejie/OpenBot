package com.openbot.connect.runtime;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

@Component
public class ConnectedAppsGrantRegistry {

    private final Map<String, ConnectedAppsGrant> grants = new ConcurrentHashMap<>();

    public void put(ConnectedAppsGrant grant) {
        grants.put(grant.getToken(), grant);
    }

    public ConnectedAppsGrant get(String token) {
        return token == null ? null : grants.get(token);
    }

    public void remove(String token) {
        if (token != null) {
            grants.remove(token);
        }
    }
}
