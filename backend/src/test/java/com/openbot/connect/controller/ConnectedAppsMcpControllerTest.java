package com.openbot.connect.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.connect.client.ComposioMcpClient;
import com.openbot.connect.dto.ConnectorAccountDto;
import com.openbot.connect.runtime.ConnectedAppsGrant;
import com.openbot.connect.runtime.ConnectedAppsGrantRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

class ConnectedAppsMcpControllerTest {

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void readOnlyBotDoesNotListOrExecuteWriteTools() {
        ConnectedAppsGrantRegistry grants = new ConnectedAppsGrantRegistry();
        grants.put(grant("read"));
        ComposioMcpClient composio = mock(ComposioMcpClient.class);
        when(composio.callTool(any(), any(), anyMap(), any())).thenReturn(json.valueToTree(Map.of(
                "content", List.of(Map.of("type", "text", "text", "ok"))
        )));
        ConnectedAppsMcpController controller = new ConnectedAppsMcpController(
                grants,
                composio,
                json
        );

        JsonNode listed = call(controller, """
                {"jsonrpc":"2.0","id":1,"method":"tools/list","params":{}}
                """);
        List<String> names = listed.path("result").path("tools").findValuesAsText("name");
        assertThat(names).contains("gmail_search_emails", "gmail_read_email");
        assertThat(names).doesNotContain("gmail_send_email", "gmail_create_draft");

        JsonNode refused = call(controller, """
                {"jsonrpc":"2.0","id":2,"method":"tools/call","params":{
                  "name":"gmail_send_email",
                  "arguments":{"to":"a@example.com","subject":"Hi","body":"Body"}
                }}
                """);
        assertThat(refused.path("result").path("isError").asBoolean()).isTrue();
        verify(composio, never()).callTool(any(), any(), anyMap(), any());
    }

    @Test
    void allowedReadToolRunsThroughComposio() {
        ConnectedAppsGrantRegistry grants = new ConnectedAppsGrantRegistry();
        grants.put(grant("read"));
        ComposioMcpClient composio = mock(ComposioMcpClient.class);
        when(composio.callTool(any(), eq("GMAIL_FETCH_EMAILS"), anyMap(), eq("acct-1")))
                .thenReturn(json.valueToTree(Map.of(
                        "content", List.of(Map.of("type", "text", "text", "[]"))
                )));
        ConnectedAppsMcpController controller = new ConnectedAppsMcpController(
                grants,
                composio,
                json
        );

        JsonNode result = call(controller, """
                {"jsonrpc":"2.0","id":3,"method":"tools/call","params":{
                  "name":"gmail_search_emails",
                  "arguments":{"query":"newer_than:7d","max_results":5}
                }}
                """);

        assertThat(result.path("result").path("isError").asBoolean()).isFalse();
        verify(composio).callTool(any(), eq("GMAIL_FETCH_EMAILS"), anyMap(), eq("acct-1"));
    }

    private JsonNode call(ConnectedAppsMcpController controller, String body) {
        try {
            ResponseEntity<JsonNode> response = controller.message(
                    "token",
                    json.readTree(body)
            );
            return response.getBody();
        } catch (Exception exception) {
            throw new AssertionError(exception);
        }
    }

    private ConnectedAppsGrant grant(String scope) {
        return new ConnectedAppsGrant(
                "token",
                "bot-1",
                "https://mcp.composio.dev/session",
                Map.of("gmail", scope),
                Map.of("gmail", List.of(new ConnectorAccountDto(
                        "acct-1",
                        "gmail",
                        "work",
                        "ACTIVE"
                )))
        );
    }
}
