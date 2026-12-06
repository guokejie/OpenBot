package com.openbot.connect.client;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.common.http.OutboundHttp;
import com.openbot.connect.domain.ConnectorException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
@Slf4j
public class ComposioMcpClient {

    private static final String PROTOCOL_VERSION = "2025-06-18";
    private static final String SESSION_HEADER = "mcp-session-id";
    private static final String PROTOCOL_HEADER = "mcp-protocol-version";

    private final RestClient client;
    private final ObjectMapper json;
    private final String apiKey;
    private final Map<String, UpstreamSession> sessions = new ConcurrentHashMap<>();

    public ComposioMcpClient(
            RestClient.Builder builder,
            ObjectMapper json,
            @Value("${openbot.composio.api-key}") String apiKey,
            @Value("${openbot.composio.proxy-url:${COMPOSIO_PROXY_URL:}}") String proxyUrl
    ) {
        this.json = json;
        this.apiKey = apiKey == null ? "" : apiKey.strip();
        this.client = builder.requestFactory(
                        OutboundHttp.requestFactory(proxyUrl, "COMPOSIO_PROXY_URL"))
                .build();
    }

    public JsonNode callTool(
            String mcpUrl,
            String toolSlug,
            Map<String, Object> arguments,
            String accountId
    ) {
        UpstreamSession session = sessions.computeIfAbsent(mcpUrl, ignored -> new UpstreamSession());
        synchronized (session) {
            try {
                ensureInitialized(mcpUrl, session);
                Map<String, Object> tool = new LinkedHashMap<>();
                tool.put("tool_slug", toolSlug);
                tool.put("arguments", arguments);
                if (accountId != null && !accountId.isBlank()) {
                    tool.put("account", accountId);
                }
                JsonNode response = request(
                        mcpUrl,
                        session,
                        "tools/call",
                        Map.of(
                                "name", "COMPOSIO_MULTI_EXECUTE_TOOL",
                                "arguments", Map.of("tools", List.of(tool))
                        )
                );
                JsonNode result = response.path("result");
                if (!result.isMissingNode() && !result.isNull()) {
                    return result;
                }
                return response;
            } catch (RestClientResponseException exception) {
                if (exception.getStatusCode().value() == 401
                        || exception.getStatusCode().value() == 404) {
                    sessions.remove(mcpUrl);
                }
                throw failure("执行连接器工具", exception);
            } catch (RestClientException exception) {
                throw failure("执行连接器工具", exception);
            }
        }
    }

    private void ensureInitialized(String mcpUrl, UpstreamSession session) {
        if (session.initialized) {
            return;
        }
        JsonNode initialized = request(
                mcpUrl,
                session,
                "initialize",
                Map.of(
                        "protocolVersion", PROTOCOL_VERSION,
                        "capabilities", Map.of(),
                        "clientInfo", Map.of(
                                "name", "openbot-connected-apps",
                                "version", "0.1.0"
                        )
                )
        );
        String protocol = initialized.path("result").path("protocolVersion").asText("");
        session.protocolVersion = protocol.isBlank() ? PROTOCOL_VERSION : protocol;
        notify(mcpUrl, session, "notifications/initialized", Map.of());
        session.initialized = true;
    }

    private JsonNode request(
            String mcpUrl,
            UpstreamSession session,
            String method,
            Map<String, Object> params
    ) {
        int id = session.nextId.getAndIncrement();
        Map<String, Object> frame = new LinkedHashMap<>();
        frame.put("jsonrpc", "2.0");
        frame.put("id", id);
        frame.put("method", method);
        frame.put("params", params);
        ResponseEntity<String> response = client.post()
                .uri(URI.create(mcpUrl))
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                .header("x-api-key", apiKey)
                .headers(headers -> {
                    if (session.sessionId != null && !session.sessionId.isBlank()) {
                        headers.set(SESSION_HEADER, session.sessionId);
                    }
                    if (session.protocolVersion != null && !session.protocolVersion.isBlank()) {
                        headers.set(PROTOCOL_HEADER, session.protocolVersion);
                    }
                })
                .body(frame)
                .retrieve()
                .toEntity(String.class);
        String sessionId = response.getHeaders().getFirst(SESSION_HEADER);
        if (sessionId != null && !sessionId.isBlank()) {
            session.sessionId = sessionId;
        }
        JsonNode parsed = parseResponse(response.getBody(), id);
        if (parsed == null) {
            throw new ConnectorException(ConnectorException.Reason.UPSTREAM,
                    "Composio MCP 没有返回有效响应");
        }
        if (parsed.has("error")) {
            String message = parsed.path("error").path("message").asText("Composio MCP 请求失败");
            throw new ConnectorException(ConnectorException.Reason.UPSTREAM, message);
        }
        return parsed;
    }

    private void notify(
            String mcpUrl,
            UpstreamSession session,
            String method,
            Map<String, Object> params
    ) {
        Map<String, Object> frame = new LinkedHashMap<>();
        frame.put("jsonrpc", "2.0");
        frame.put("method", method);
        frame.put("params", params);
        client.post()
                .uri(URI.create(mcpUrl))
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                .header("x-api-key", apiKey)
                .headers(headers -> {
                    if (session.sessionId != null && !session.sessionId.isBlank()) {
                        headers.set(SESSION_HEADER, session.sessionId);
                    }
                    if (session.protocolVersion != null && !session.protocolVersion.isBlank()) {
                        headers.set(PROTOCOL_HEADER, session.protocolVersion);
                    }
                })
                .body(frame)
                .retrieve()
                .toBodilessEntity();
    }

    private JsonNode parseResponse(String body, int requestId) {
        if (body == null || body.isBlank()) {
            return null;
        }
        String trimmed = body.strip();
        if (trimmed.startsWith("{")) {
            return readJson(trimmed);
        }
        JsonNode last = null;
        for (String line : trimmed.split("\\R")) {
            String value = line.startsWith("data:") ? line.substring(5).strip() : "";
            if (value.isEmpty() || "[DONE]".equals(value)) {
                continue;
            }
            JsonNode frame = readJson(value);
            if (frame == null) {
                continue;
            }
            if (frame.path("id").asInt(Integer.MIN_VALUE) == requestId) {
                return frame;
            }
            last = frame;
        }
        return last;
    }

    private JsonNode readJson(String value) {
        try {
            return json.readTree(value);
        } catch (JsonProcessingException exception) {
            return null;
        }
    }

    private ConnectorException failure(String operation, RestClientException exception) {
        String prefix = "Composio " + operation + "失败";
        if (exception instanceof RestClientResponseException response) {
            int status = response.getStatusCode().value();
            String message = prefix + "（HTTP " + status + "）";
            log.warn("{}", message);
            return new ConnectorException(ConnectorException.Reason.UPSTREAM, message);
        }
        if (exception instanceof ResourceAccessException access) {
            String message = prefix + "（" + access.getMostSpecificCause().getClass().getSimpleName()
                    + "），请检查网络或代理配置";
            log.warn("{}", message);
            return new ConnectorException(ConnectorException.Reason.UPSTREAM, message);
        }
        log.warn("{}（{}）", prefix, exception.getClass().getSimpleName());
        return new ConnectorException(ConnectorException.Reason.UPSTREAM,
                prefix + "，无法读取上游响应");
    }

    private static final class UpstreamSession {

        private final AtomicInteger nextId = new AtomicInteger(1);
        private volatile String sessionId;
        private volatile String protocolVersion;
        private volatile boolean initialized;
    }
}
