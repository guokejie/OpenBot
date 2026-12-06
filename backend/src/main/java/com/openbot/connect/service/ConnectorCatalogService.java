package com.openbot.connect.service;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.openbot.connect.client.ComposioClient;
import com.openbot.connect.domain.ConnectorDefinition;
import com.openbot.connect.domain.ConnectorException;
import com.openbot.connect.dto.ConnectorCatalogDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class ConnectorCatalogService {

    private static final Duration CACHE_TTL = Duration.ofMinutes(15);
    private static final Duration RETRY_DELAY = Duration.ofSeconds(30);

    private static final List<ConnectorDefinition> CURATED = List.of(
            new ConnectorDefinition("slack", "Slack", "在 Slack 频道中与 OpenBot 对话。", List.of("沟通")),
            new ConnectorDefinition("discord", "Discord", "在 Discord 频道中提及 OpenBot。", List.of("沟通")),
            new ConnectorDefinition("lark", "Lark (Feishu) · 飞书", "在飞书中与 OpenBot 协作。", List.of("沟通")),
            new ConnectorDefinition("resend", "Resend", "发送事务性邮件。", List.of("沟通")),
            new ConnectorDefinition("gmail", "Gmail", "读取、草拟并发送邮件。", List.of("沟通")),
            new ConnectorDefinition("linear", "Linear", "跟踪议题与项目。", List.of("项目与任务")),
            new ConnectorDefinition("jira", "Jira", "管理议题与项目。", List.of("项目与任务")),
            new ConnectorDefinition("asana", "Asana", "管理任务与项目。", List.of("项目与任务")),
            new ConnectorDefinition("trello", "Trello", "管理看板、列表、卡片和评论。", List.of("项目与任务")),
            new ConnectorDefinition("calendar", "Google Calendar", "查看日程并安排活动。", List.of("项目与任务")),
            new ConnectorDefinition("notion", "Notion", "访问页面、数据库与文档。", List.of("文档与知识")),
            new ConnectorDefinition("plaud", "Plaud", "管理录音、转写与摘要。", List.of("文档与知识")),
            new ConnectorDefinition("drive", "Google Drive", "搜索、读取并保存文件。", List.of("文档与知识")),
            new ConnectorDefinition("github", "GitHub", "查看仓库、议题与拉取请求。", List.of("代码")),
            new ConnectorDefinition("gitlab", "GitLab", "查看仓库与合并请求。", List.of("代码")),
            new ConnectorDefinition("aws", "AWS", "EC2、S3、EKS、Lambda、IAM 与 CloudWatch。", List.of("云端")),
            new ConnectorDefinition("google-cloud", "Google Cloud / Firebase", "GKE、Compute、Cloud Run、IAM 与 Firebase。", List.of("云端")));

    private static final ConnectorCatalogDto FALLBACK = new ConnectorCatalogDto(CURATED, "curated", false);

    private final ComposioClient composio;
    private final boolean enabled;
    private ConnectorCatalogDto snapshot = FALLBACK;
    private Instant nextRefresh = Instant.EPOCH;

    public ConnectorCatalogService(ComposioClient composio, @Value("${openbot.composio.api-key}") String apiKey) {
        this.composio = composio;
        this.enabled = !apiKey.isBlank();
    }

    public synchronized ConnectorCatalogDto catalog() {
        if (!enabled || Instant.now().isBefore(nextRefresh)) {
            return snapshot;
        }

        try {
            List<ConnectorDefinition> toolkits = composio.listToolkits();
            if (toolkits.isEmpty()) {
                nextRefresh = Instant.now().plus(RETRY_DELAY);
                return lastKnownCatalog();
            }
            snapshot = new ConnectorCatalogDto(keepAccountCards(toolkits), "api", false);
            nextRefresh = Instant.now().plus(CACHE_TTL);
        } catch (ConnectorException exception) {
            log.debug("Composio catalog fallback: {}", exception.getMessage());
            nextRefresh = Instant.now().plus(RETRY_DELAY);
            return lastKnownCatalog();
        }
        return snapshot;
    }

    private ConnectorCatalogDto lastKnownCatalog() {
        if (snapshot != FALLBACK && !snapshot.isStale()) {
            snapshot = new ConnectorCatalogDto(snapshot.getCards(), snapshot.getSource(), true);
        }
        return snapshot;
    }

    private List<ConnectorDefinition> keepAccountCards(List<ConnectorDefinition> toolkits) {
        Map<String, ConnectorDefinition> cards = new LinkedHashMap<>();
        for (ConnectorDefinition toolkit : toolkits) {
            cards.put(toolkit.getSlug(), toolkit);
        }
        for (ConnectorDefinition definition : CURATED) {
            if ("github".equals(definition.getSlug()) || "gmail".equals(definition.getSlug())) {
                cards.putIfAbsent(definition.getSlug(), definition);
            }
        }
        return List.copyOf(cards.values());
    }
}
