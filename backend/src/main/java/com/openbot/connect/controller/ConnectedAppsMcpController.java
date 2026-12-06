package com.openbot.connect.controller;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.connect.client.ComposioMcpClient;
import com.openbot.connect.domain.ConnectorException;
import com.openbot.connect.dto.ConnectorAccountDto;
import com.openbot.connect.runtime.ConnectedAppsGrant;
import com.openbot.connect.runtime.ConnectedAppsGrantRegistry;
import com.openbot.connect.tool.ConnectedAppTool;
import com.openbot.connect.tool.ConnectedAppTools;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/internal/connected-apps/mcp")
@Slf4j
public class ConnectedAppsMcpController {

    private final ConnectedAppsGrantRegistry grants;
    private final ComposioMcpClient composio;
    private final ObjectMapper json;

    public ConnectedAppsMcpController(
            ConnectedAppsGrantRegistry grants,
            ComposioMcpClient composio,
            ObjectMapper json
    ) {
        this.grants = grants;
        this.composio = composio;
        this.json = json;
    }

    @PostMapping(value = "/{token}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<JsonNode> message(
            @PathVariable String token,
            @RequestBody JsonNode body
    ) {
        ConnectedAppsGrant grant = grants.get(token);
        if (grant == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(error(null, -32001, "连接会话已结束"));
        }
        String method = body.path("method").asText("");
        JsonNode id = body.get("id");
        if (id == null || method.startsWith("notifications/")) {
            return ResponseEntity.accepted().build();
        }
        JsonNode params = body.path("params");
        try {
            JsonNode result = switch (method) {
                case "initialize" -> initialize(grant, id, params);
                case "ping" -> success(id, Map.of());
                case "tools/list" -> listTools(grant, id);
                case "tools/call" -> callTool(grant, id, params);
                default -> error(id, -32601, "不支持这个 MCP 方法");
            };
            return ResponseEntity.ok(result);
        } catch (IllegalArgumentException exception) {
            return ResponseEntity.ok(toolError(id, exception.getMessage()));
        } catch (ConnectorException exception) {
            log.warn("Connected app tool failed for {}: {}", grant.getBotId(), exception.getMessage());
            return ResponseEntity.ok(toolError(id, exception.getMessage()));
        }
    }

    private JsonNode initialize(ConnectedAppsGrant grant, JsonNode id, JsonNode params) {
        String requested = params.path("protocolVersion").asText("2025-06-18");
        return success(id, Map.of(
                "protocolVersion", requested,
                "capabilities", Map.of("tools", Map.of("listChanged", false)),
                "serverInfo", Map.of(
                        "name", "openbot-connected-apps",
                        "title", "OpenBot 连接的应用",
                        "version", "0.1.0"
                ),
                "instructions", "只调用当前 Bot 已获授权的应用工具。写操作仍需用户审批。"
        ));
    }

    private JsonNode listTools(ConnectedAppsGrant grant, JsonNode id) {
        List<Map<String, Object>> tools = new ArrayList<>();
        for (Map.Entry<String, String> scope : grant.getScopes().entrySet()) {
            List<ConnectorAccountDto> accounts = grant.getAccounts().get(scope.getKey());
            if (accounts == null || accounts.isEmpty()) {
                continue;
            }
            for (ConnectedAppTool tool : ConnectedAppTools.visibleFor(scope.getValue())) {
                if (!scope.getKey().equals(tool.getApp())) {
                    continue;
                }
                Map<String, Object> properties = new LinkedHashMap<>(tool.getProperties());
                if (accounts.size() > 1) {
                    properties.put("account", Map.of(
                            "type", "string",
                            "description", "要使用的已连接账号 ID",
                            "enum", accounts.stream().map(ConnectorAccountDto::getId).toList()
                    ));
                }
                List<String> required = new ArrayList<>(tool.getRequired());
                if (accounts.size() > 1) {
                    required.add("account");
                }
                Map<String, Object> inputSchema = new LinkedHashMap<>();
                inputSchema.put("type", "object");
                inputSchema.put("properties", properties);
                if (!required.isEmpty()) {
                    inputSchema.put("required", required);
                }

                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("name", tool.getName());
                entry.put("description", tool.getDescription());
                entry.put("inputSchema", inputSchema);
                entry.put("annotations", Map.of("readOnlyHint", tool.isReadOnly()));
                tools.add(entry);
            }
        }
        return success(id, Map.of("tools", tools));
    }

    private JsonNode callTool(ConnectedAppsGrant grant, JsonNode id, JsonNode params) {
        String name = params.path("name").asText("");
        ConnectedAppTool tool = ConnectedAppTools.find(name);
        if (tool == null) {
            throw new IllegalArgumentException("未知的工具：" + name);
        }
        String scope = grant.getScopes().get(tool.getApp());
        if (scope == null) {
            throw new IllegalArgumentException("这个 Bot 没有获准使用 " + tool.getApp());
        }
        if ("read".equals(scope) && !tool.isReadOnly()) {
            throw new IllegalArgumentException("这个 Bot 对 " + tool.getApp() + " 只有只读权限");
        }
        List<ConnectorAccountDto> accounts = grant.getAccounts().get(tool.getApp());
        if (accounts == null || accounts.isEmpty()) {
            throw new IllegalArgumentException("这个应用没有可用的已连接账号");
        }
        JsonNode input = params.path("arguments");
        String requestedAccount = input.path("account").asText("").trim();
        String account;
        if (accounts.size() == 1) {
            account = accounts.getFirst().getId();
            if (!requestedAccount.isEmpty() && !requestedAccount.equals(account)) {
                throw new IllegalArgumentException("不能使用这个 Bot 未获准的账号");
            }
        } else {
            if (requestedAccount.isEmpty()) {
                throw new IllegalArgumentException("这个应用有多个账号，请通过 account 选择");
            }
            boolean allowed = accounts.stream().anyMatch(candidate -> requestedAccount.equals(candidate.getId()));
            if (!allowed) {
                throw new IllegalArgumentException("不能使用这个 Bot 未获准的账号");
            }
            account = requestedAccount;
        }
        Map<String, Object> arguments = ConnectedAppTools.composioArguments(tool, input);
        JsonNode result = composio.callTool(
                grant.getMcpUrl(),
                tool.getComposioSlug(),
                arguments,
                account
        );
        return success(id, result);
    }

    private JsonNode success(JsonNode id, Object result) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("jsonrpc", "2.0");
        response.put("id", id);
        response.put("result", result);
        return json.valueToTree(response);
    }

    private JsonNode toolError(JsonNode id, String message) {
        return success(id, Map.of(
                "content", List.of(Map.of("type", "text", "text", message)),
                "isError", true
        ));
    }

    private JsonNode error(JsonNode id, int code, String message) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("jsonrpc", "2.0");
        response.put("id", id);
        response.put("error", Map.of("code", code, "message", message));
        return json.valueToTree(response);
    }
}
