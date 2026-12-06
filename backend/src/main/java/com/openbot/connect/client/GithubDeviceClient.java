package com.openbot.connect.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.common.http.OutboundHttp;
import com.openbot.connect.domain.ConnectorException;
import com.openbot.connect.dto.GithubDeviceCodeDto;
import com.openbot.connect.dto.GithubTokenPollDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class GithubDeviceClient {

    public static final String VERIFICATION_URL = "https://github.com/login/device";
    private static final String DEVICE_GRANT = "urn:ietf:params:oauth:grant-type:device_code";

    private final RestClient oauth;
    private final RestClient api;
    private final String clientId;
    private final String scopes;
    private final ObjectMapper objectMapper;

    public GithubDeviceClient(RestClient.Builder builder,
            ObjectMapper objectMapper,
            @Value("${openbot.github.oauth-client-id:${GITHUB_OAUTH_CLIENT_ID:}}") String clientId,
            @Value("${openbot.github.oauth-scopes:repo read:user read:org}") String scopes,
            @Value("${openbot.github.proxy-url:${GITHUB_PROXY_URL:${COMPOSIO_PROXY_URL:}}}") String proxyUrl) {
        this.clientId = clientId.strip();
        this.scopes = scopes.strip();
        this.objectMapper = objectMapper;
        JdkClientHttpRequestFactory factory = OutboundHttp.requestFactory(proxyUrl, "GITHUB_PROXY_URL");
        oauth = builder.clone().baseUrl("https://github.com").requestFactory(factory).build();
        api = builder.clone().baseUrl("https://api.github.com").requestFactory(factory).build();
    }

    public boolean isConfigured() {
        return !clientId.isBlank();
    }

    public GithubDeviceCodeDto requestCode() {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", clientId);
        form.add("scope", scopes);
        JsonNode response = post("/login/device/code", form);
        String deviceCode = response.path("device_code").asText();
        String userCode = response.path("user_code").asText();
        int expiresIn = response.path("expires_in").asInt();
        int interval = response.path("interval").asInt();
        if (deviceCode.isBlank() || !userCode.matches("[A-Za-z0-9-]{4,16}") || expiresIn <= 0 || interval <= 0
                || !VERIFICATION_URL.equals(response.path("verification_uri").asText())) {
            if ("device_flow_disabled".equals(response.path("error").asText())) {
                throw failure("请在 GitHub OAuth App 中启用 Device Flow");
            }
            throw failure("GitHub 未返回有效的设备码，请检查 OAuth App 的 Client ID 和 Device Flow 设置");
        }
        return new GithubDeviceCodeDto(deviceCode, userCode, expiresIn, interval);
    }

    public GithubTokenPollDto poll(String deviceCode) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", clientId);
        form.add("device_code", deviceCode);
        form.add("grant_type", DEVICE_GRANT);
        JsonNode response = post("/login/oauth/access_token", form);
        return new GithubTokenPollDto(response.path("access_token").asText(),
                response.path("error").asText(), response.path("interval").asInt());
    }

    public String login(String token) {
        try {
            JsonNode profile = api.get().uri("/user").headers(headers -> headers.setBearerAuth(token))
                    .accept(MediaType.APPLICATION_JSON).retrieve().body(JsonNode.class);
            if (profile == null || profile.path("login").asText().isBlank()) {
                throw failure("GitHub 未返回账号信息，请重新连接");
            }
            return profile.path("login").asText();
        } catch (RestClientException exception) {
            throw requestFailed("验证账号", exception);
        }
    }

    private JsonNode post(String path, MultiValueMap<String, String> form) {
        try {
            JsonNode body = oauth.post().uri(path).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .accept(MediaType.APPLICATION_JSON).body(form).retrieve().body(JsonNode.class);
            if (body == null) {
                throw failure("GitHub 授权响应为空，请重试");
            }
            return body;
        } catch (RestClientException exception) {
            throw requestFailed("设备授权", exception);
        }
    }

    private ConnectorException requestFailed(String operation, RestClientException exception) {
        if (exception instanceof RestClientResponseException responseException) {
            JsonNode response = responseBody(responseException);
            if ("device_flow_disabled".equals(response.path("error").asText())) {
                return failure("这个 GitHub OAuth App 还没有启用 Device Flow，请在 OAuth App 设置中勾选 Enable Device Flow 后重试");
            }
            return failure("GitHub " + operation + "失败（HTTP " + responseException.getStatusCode().value() + "）");
        }
        return failure("GitHub " + operation + "失败，请检查后端网络和代理后重试");
    }

    private JsonNode responseBody(RestClientResponseException exception) {
        try {
            return objectMapper.readTree(exception.getResponseBodyAsString());
        } catch (Exception ignored) {
            return objectMapper.createObjectNode();
        }
    }

    private ConnectorException failure(String message) {
        return new ConnectorException(ConnectorException.Reason.UPSTREAM, message);
    }
}
