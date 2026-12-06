package com.openbot.connect.client;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.openbot.common.http.OutboundHttp;
import com.openbot.connect.domain.ConnectorDefinition;
import com.openbot.connect.domain.ConnectorException;
import com.openbot.connect.dto.ConnectorAccountDto;
import com.openbot.connect.dto.ConnectorAuthorizationDto;
import com.openbot.connect.dto.ComposioSessionDto;
import com.openbot.connect.dto.ComposioUserCandidatesDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
@Slf4j
public class ComposioClient {

    private static final String ACCOUNTS = "/api/v3.1/connected_accounts";
    private static final String TOOLKITS = "/api/v3.1/toolkits";
    private static final String SESSIONS = "/api/v3.1/tool_router/session";
    private static final int TOOLKIT_PAGE_SIZE = 500;
    private static final int MAX_TOOLKIT_PAGES = 10;
    private static final int ACCOUNT_PAGE_SIZE = 50;
    private static final int MAX_ACCOUNT_PAGES = 20;

    private final RestClient client;

    public ComposioClient(RestClient.Builder builder, @Value("${openbot.composio.api-key}") String apiKey,
            @Value("${openbot.composio.proxy-url:${COMPOSIO_PROXY_URL:}}") String proxyUrl) {
        client = builder.baseUrl("https://backend.composio.dev")
                .requestFactory(OutboundHttp.requestFactory(proxyUrl, "COMPOSIO_PROXY_URL"))
                .defaultHeader("x-api-key", apiKey.strip())
                .build();
    }

    public ConnectorAuthorizationDto authorize(String userId, String authConfigId) {
        JsonNode response = post("/link", Map.of("user_id", userId, "auth_config_id", authConfigId), "创建授权链接");
        String id = response.path("connected_account_id").asText();
        try {
            URI url = URI.create(response.path("redirect_url").asText());
            if (!id.isBlank() && "https".equals(url.getScheme()) && "connect.composio.dev".equalsIgnoreCase(url.getHost())
                    && url.getUserInfo() == null && (url.getPort() == -1 || url.getPort() == 443)) {
                return new ConnectorAuthorizationDto(url.toString(), id);
            }
        } catch (IllegalArgumentException exception) {
            throw new ConnectorException(ConnectorException.Reason.UPSTREAM, "Composio 返回了无效的授权地址");
        }
        throw new ConnectorException(ConnectorException.Reason.UPSTREAM, "Composio 返回了无效的授权地址");
    }

    public String completeAuthorization(String userId, String sessionUri) {
        JsonNode response = post("/complete_auth", Map.of("user_id", userId, "session_uri", sessionUri), "完成授权");
        String id = response.path("connected_account_id").asText();
        if (id.isBlank()) {
            throw unavailable();
        }
        return id;
    }

    public List<ConnectorDefinition> listToolkits() {
        Map<String, ConnectorDefinition> cards = new LinkedHashMap<>();
        Set<String> cursors = new HashSet<>();
        String cursor = "";
        try {
            for (int pageIndex = 0; pageIndex < MAX_TOOLKIT_PAGES; pageIndex++) {
                JsonNode page = toolkitPage(cursor);
                if (page == null || !page.path("items").isArray()) {
                    throw unavailable();
                }
                for (JsonNode item : page.path("items")) {
                    String slug = item.path("slug").asText().trim();
                    String label = item.path("name").asText().trim();
                    if (!slug.isBlank() && !label.isBlank()) {
                        JsonNode metadata = item.path("meta");
                        cards.putIfAbsent(slug, new ConnectorDefinition(slug, label,
                                metadata.path("description").asText(""), toolkitCategories(metadata)));
                    }
                }
                cursor = page.path("next_cursor").asText("").trim();
                if (cursor.isEmpty()) {
                    return List.copyOf(cards.values());
                }
                if (!cursors.add(cursor)) {
                    throw unavailable();
                }
            }
        } catch (RestClientException exception) {
            throw requestFailed("读取目录", exception);
        }
        throw unavailable();
    }

    private JsonNode toolkitPage(String cursor) {
        return client.get().uri(builder -> {
            builder.path(TOOLKITS).queryParam("limit", TOOLKIT_PAGE_SIZE).queryParam("sort_by", "usage");
            if (cursor.isEmpty()) {
                return builder.build();
            }
            return builder.queryParam("cursor", "{cursor}").build(cursor);
        }).retrieve().body(JsonNode.class);
    }

    private List<String> toolkitCategories(JsonNode metadata) {
        List<String> categories = new ArrayList<>();
        for (JsonNode category : metadata.path("categories")) {
            String name = category.path("name").asText().trim();
            if (!name.isBlank()) {
                categories.add(name);
            }
        }
        return categories.isEmpty() ? List.of("其他") : categories.stream().distinct().toList();
    }

    public List<ConnectorAccountDto> accounts(String userId, Set<String> providers) {
        List<ConnectorAccountDto> accounts = new ArrayList<>();
        if (providers.isEmpty()) {
            return accounts;
        }
        Set<String> cursors = new HashSet<>();
        String cursor = "";
        try {
            for (int pageIndex = 0; pageIndex < MAX_ACCOUNT_PAGES; pageIndex++) {
                String pageCursor = cursor;
                JsonNode page = client.get().uri(builder -> {
                    builder.path(ACCOUNTS).queryParam("user_ids", userId).queryParam("limit", ACCOUNT_PAGE_SIZE);
                    if (!pageCursor.isBlank()) {
                        builder.queryParam("cursor", pageCursor);
                    }
                    return builder.build();
                }).retrieve().body(JsonNode.class);
                if (page == null || !page.path("items").isArray()) {
                    throw unavailable();
                }
                for (JsonNode item : page.path("items")) {
                    String id = item.path("id").asText();
                    String provider = item.path("toolkit").path("slug").asText();
                    if (userId.equals(item.path("user_id").asText())
                            && providers.contains(provider)) {
                        accounts.add(new ConnectorAccountDto(id, provider, item.path("alias").asText(""),
                                item.path("status").asText()));
                    }
                }
                cursor = page.path("next_cursor").asText("").trim();
                if (cursor.isEmpty()) {
                    return accounts;
                }
                if (!cursors.add(cursor)) {
                    throw unavailable();
                }
            }
        } catch (RestClientException exception) {
            throw requestFailed("查询连接", exception);
        }
        throw unavailable();
    }

    public ComposioUserCandidatesDto discoverInstallationUsers(Set<String> providers) {
        Set<String> users = new HashSet<>();
        Set<String> cursors = new HashSet<>();
        String cursor = "";
        try {
            for (int pageIndex = 0; pageIndex < 4; pageIndex++) {
                String pageCursor = cursor;
                JsonNode page = client.get().uri(builder -> {
                    builder.path(ACCOUNTS).queryParam("limit", ACCOUNT_PAGE_SIZE);
                    if (!pageCursor.isBlank()) {
                        builder.queryParam("cursor", pageCursor);
                    }
                    return builder.build();
                }).retrieve().body(JsonNode.class);
                if (page == null || !page.path("items").isArray()) {
                    throw unavailable();
                }
                for (JsonNode item : page.path("items")) {
                    String userId = item.path("user_id").asText("");
                    String provider = item.path("toolkit").path("slug").asText("");
                    String status = item.path("status").asText("");
                    if ((userId.startsWith("openbot_") || userId.startsWith("openbot-"))
                            && providers.contains(provider)
                            && "ACTIVE".equalsIgnoreCase(status)) {
                        users.add(userId);
                    }
                }
                cursor = page.path("next_cursor").asText("").trim();
                if (cursor.isEmpty()) {
                    return new ComposioUserCandidatesDto(Set.copyOf(users), false);
                }
                if (!cursors.add(cursor)) {
                    throw unavailable();
                }
            }
            return new ComposioUserCandidatesDto(Set.copyOf(users), true);
        } catch (RestClientException exception) {
            throw requestFailed("读取本机历史身份", exception);
        }
    }

    public Optional<ComposioSessionDto> session(String sessionId) {
        try {
            JsonNode response = client.get().uri(SESSIONS + "/{id}", sessionId)
                    .retrieve().body(JsonNode.class);
            return response == null ? Optional.empty() : Optional.of(sessionFrom(response));
        } catch (RestClientResponseException exception) {
            if (exception.getStatusCode().value() == 404) {
                return Optional.empty();
            }
            throw requestFailed("读取连接会话", exception);
        } catch (RestClientException exception) {
            throw requestFailed("读取连接会话", exception);
        }
    }

    public ComposioSessionDto createSession(
            String userId,
            Map<String, String> authConfigs
    ) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("user_id", userId);
        body.put("manage_connections", Map.of(
                "enable", true,
                "enable_wait_for_connections", true,
                "enable_connection_removal", true
        ));
        body.put("multi_account", Map.of(
                "enable", true,
                "max_accounts_per_toolkit", 10,
                "require_explicit_selection", true
        ));
        if (!authConfigs.isEmpty()) {
            body.put("auth_configs", authConfigs);
        }
        try {
            JsonNode response = client.post().uri(SESSIONS)
                    .contentType(MediaType.APPLICATION_JSON).body(body)
                    .retrieve().body(JsonNode.class);
            if (response == null) {
                throw unavailable();
            }
            return sessionFrom(response);
        } catch (RestClientException exception) {
            throw requestFailed("创建连接会话", exception);
        }
    }

    private ComposioSessionDto sessionFrom(JsonNode response) {
        String id = response.path("session_id").asText("").trim();
        String userId = response.path("config").path("user_id").asText("").trim();
        String url = response.path("mcp").path("url").asText("").trim();
        String type = response.path("mcp").path("type").asText("http").trim();
        if (id.isEmpty() || url.isEmpty() || !trustedMcpUrl(url)
                || (!type.equals("http") && !type.equals("sse"))) {
            throw new ConnectorException(ConnectorException.Reason.UPSTREAM,
                    "Composio 返回了无效的连接会话");
        }
        return new ComposioSessionDto(id, userId, url, type);
    }

    private boolean trustedMcpUrl(String raw) {
        try {
            URI url = URI.create(raw);
            if (!"https".equals(url.getScheme()) || url.getUserInfo() != null) {
                return false;
            }
            String host = url.getHost();
            return "composio.dev".equalsIgnoreCase(host)
                    || host.toLowerCase().endsWith(".composio.dev");
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    public void disconnect(String id) {
        try {
            client.delete().uri(ACCOUNTS + "/{id}", id).retrieve().toBodilessEntity();
        } catch (RestClientException exception) {
            throw requestFailed("断开连接", exception);
        }
    }

    private JsonNode post(String path, Map<String, String> data, String operation) {
        try {
            JsonNode response = client.post().uri(ACCOUNTS + path)
                    .contentType(MediaType.APPLICATION_JSON).body(data).retrieve().body(JsonNode.class);
            if (response == null) {
                throw unavailable();
            }
            return response;
        } catch (RestClientException exception) {
            throw requestFailed(operation, exception);
        }
    }

    private ConnectorException requestFailed(String operation, RestClientException exception) {
        String prefix = "Composio " + operation + "失败";
        if (exception instanceof RestClientResponseException responseException) {
            int status = responseException.getStatusCode().value();
            String hint = switch (status) {
                case 401 -> "请检查后端实际加载的项目 API Key 是否有效";
                case 403 -> "请检查项目 API Key 是否拥有当前接口所需的权限";
                case 404 -> "请检查资源或 Auth Config ID 是否属于该 Composio 项目";
                case 407 -> "请检查 HTTP 代理配置和代理认证";
                case 429 -> "请求超过 Composio 的限额，请稍后重试";
                default -> "请检查 Composio 项目配置或稍后重试";
            };
            String message = prefix + "（HTTP " + status + "），" + hint;
            log.warn("{}", message);
            return new ConnectorException(ConnectorException.Reason.UPSTREAM, message);
        }
        if (exception instanceof ResourceAccessException accessException) {
            String cause = accessException.getMostSpecificCause().getClass().getSimpleName();
            String message = prefix + "（" + cause + "），请检查 Java 进程的网络和代理设置";
            log.warn("{}", message);
            return new ConnectorException(ConnectorException.Reason.UPSTREAM, message);
        }
        log.warn("{}（响应解析异常：{}）", prefix, exception.getClass().getSimpleName());
        return new ConnectorException(ConnectorException.Reason.UPSTREAM, prefix + "，无法读取上游响应");
    }

    private ConnectorException unavailable() {
        return new ConnectorException(ConnectorException.Reason.UPSTREAM, "Composio 请求失败，请确认服务配置后重试");
    }
}
