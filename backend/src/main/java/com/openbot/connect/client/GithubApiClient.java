package com.openbot.connect.client;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.openbot.common.http.OutboundHttp;
import com.openbot.connect.domain.ConnectorException;
import com.openbot.connect.dto.GithubRepositoryDto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

@Component
public class GithubApiClient {

    private final RestClient api;

    public GithubApiClient(RestClient.Builder builder,
            @Value("${openbot.github.proxy-url:${GITHUB_PROXY_URL:${COMPOSIO_PROXY_URL:}}}") String proxyUrl) {
        api = builder.clone().baseUrl("https://api.github.com")
                .requestFactory(OutboundHttp.requestFactory(proxyUrl, "GITHUB_PROXY_URL"))
                .build();
    }

    public List<GithubRepositoryDto> repositories(String token, int page, int perPage) {
        try {
            JsonNode response = api.get()
                    .uri(builder -> builder.path("/user/repos")
                            .queryParam("affiliation", "owner,collaborator,organization_member")
                            .queryParam("sort", "updated")
                            .queryParam("direction", "desc")
                            .queryParam("page", page)
                            .queryParam("per_page", perPage)
                            .build())
                    .headers(headers -> headers.setBearerAuth(token))
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(JsonNode.class);
            if (response == null || !response.isArray()) {
                throw failure("GitHub 未返回仓库列表");
            }
            List<GithubRepositoryDto> repositories = new ArrayList<>();
            for (JsonNode repository : response) {
                String id = repository.path("id").asText();
                String fullName = repository.path("full_name").asText();
                String url = repository.path("html_url").asText();
                if (!id.isBlank() && !fullName.isBlank() && url.startsWith("https://github.com/")) {
                    repositories.add(new GithubRepositoryDto(
                            id,
                            fullName,
                            repository.path("description").asText(""),
                            repository.path("private").asBoolean(false),
                            repository.path("language").asText(""),
                            repository.path("default_branch").asText(""),
                            url,
                            repository.path("updated_at").asText("")));
                }
            }
            return repositories;
        } catch (RestClientException exception) {
            throw requestFailed(exception);
        }
    }

    private ConnectorException requestFailed(RestClientException exception) {
        if (exception instanceof RestClientResponseException responseException) {
            int status = responseException.getStatusCode().value();
            if (status == 401) {
                return new ConnectorException(ConnectorException.Reason.FORBIDDEN,
                        "GitHub 登录已失效，请重新连接");
            }
            if (status == 403 && responseException.getResponseHeaders() != null
                    && responseException.getResponseHeaders().getFirst("X-RateLimit-Remaining") != null
                    && "0".equals(responseException.getResponseHeaders().getFirst("X-RateLimit-Remaining"))) {
                return new ConnectorException(ConnectorException.Reason.UPSTREAM,
                        "GitHub API 请求次数已达上限，请稍后重试");
            }
            return new ConnectorException(ConnectorException.Reason.UPSTREAM,
                    "读取 GitHub 仓库失败（HTTP " + status + "）");
        }
        return new ConnectorException(ConnectorException.Reason.UPSTREAM,
                "读取 GitHub 仓库失败，请检查后端网络和代理后重试");
    }

    private ConnectorException failure(String message) {
        return new ConnectorException(ConnectorException.Reason.UPSTREAM, message);
    }
}
