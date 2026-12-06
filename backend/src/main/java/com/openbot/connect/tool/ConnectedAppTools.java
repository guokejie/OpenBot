package com.openbot.connect.tool;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;

public final class ConnectedAppTools {

    private static final Map<String, ConnectedAppTool> BY_NAME;
    public static final List<ConnectedAppTool> ALL = List.of(
            tool(
                    "gmail_search_emails",
                    "gmail",
                    "GMAIL_FETCH_EMAILS",
                    "搜索当前用户的 Gmail。可使用 Gmail 搜索语法，例如 from:someone@example.com newer_than:7d。",
                    true,
                    properties(
                            "query", text("Gmail 搜索词"),
                            "max_results", integer("返回数量，1 到 50", 1, 50)
                    ),
                    List.of()
            ),
            tool(
                    "gmail_read_email",
                    "gmail",
                    "GMAIL_FETCH_MESSAGE_BY_MESSAGE_ID",
                    "读取一封 Gmail 邮件，包括正文和附件名称。message_id 来自 gmail_search_emails。",
                    true,
                    properties("message_id", text("邮件 ID")),
                    List.of("message_id")
            ),
            tool(
                    "gmail_read_thread",
                    "gmail",
                    "GMAIL_FETCH_MESSAGE_BY_THREAD_ID",
                    "读取一整段 Gmail 邮件会话。thread_id 来自 gmail_search_emails。",
                    true,
                    properties("thread_id", text("邮件会话 ID")),
                    List.of("thread_id")
            ),
            tool(
                    "gmail_create_draft",
                    "gmail",
                    "GMAIL_CREATE_EMAIL_DRAFT",
                    "创建 Gmail 草稿，不会发送。回复邮件时应使用原邮件的 thread_id。",
                    false,
                    properties(
                            "to", text("收件人地址，多个地址用逗号分隔"),
                            "subject", text("主题；回复时通常留空"),
                            "body", text("邮件正文"),
                            "thread_id", text("回复邮件时对应的会话 ID")
                    ),
                    List.of("to", "body")
            ),
            tool(
                    "gmail_send_email",
                    "gmail",
                    "GMAIL_SEND_EMAIL",
                    "立即从当前用户的 Gmail 发送邮件。只有用户明确要求发送时才使用。",
                    false,
                    properties(
                            "to", text("收件人地址，多个地址用逗号分隔"),
                            "subject", text("邮件主题"),
                            "body", text("邮件正文"),
                            "cc", text("抄送地址，多个地址用逗号分隔")
                    ),
                    List.of("to", "subject", "body")
            ),
            tool(
                    "github_list_repositories",
                    "github",
                    "GITHUB_LIST_REPOSITORIES_FOR_THE_AUTHENTICATED_USER",
                    "列出当前 GitHub 账号可访问的仓库。",
                    true,
                    properties(
                            "page", integer("页码", 1, 1000),
                            "per_page", integer("每页数量，1 到 100", 1, 100)
                    ),
                    List.of()
            ),
            tool(
                    "github_search_repositories",
                    "github",
                    "GITHUB_SEARCH_REPOSITORIES",
                    "按关键词搜索 GitHub 仓库。",
                    true,
                    properties(
                            "query", text("GitHub 仓库搜索词"),
                            "per_page", integer("每页数量，1 到 100", 1, 100)
                    ),
                    List.of("query")
            ),
            tool(
                    "github_get_repository",
                    "github",
                    "GITHUB_GET_A_REPOSITORY",
                    "读取一个 GitHub 仓库的基本信息。",
                    true,
                    properties(
                            "owner", text("仓库 owner"),
                            "repo", text("仓库名称")
                    ),
                    List.of("owner", "repo")
            ),
            tool(
                    "github_create_issue",
                    "github",
                    "GITHUB_CREATE_AN_ISSUE",
                    "在 GitHub 仓库中创建 issue。",
                    false,
                    properties(
                            "owner", text("仓库 owner"),
                            "repo", text("仓库名称"),
                            "title", text("Issue 标题"),
                            "body", text("Issue 内容")
                    ),
                    List.of("owner", "repo", "title")
            ),
            tool(
                    "github_create_pull_request",
                    "github",
                    "GITHUB_CREATE_A_PULL_REQUEST",
                    "创建 GitHub Pull Request。",
                    false,
                    properties(
                            "owner", text("仓库 owner"),
                            "repo", text("仓库名称"),
                            "title", text("Pull Request 标题"),
                            "head", text("包含改动的分支"),
                            "base", text("目标分支"),
                            "body", text("Pull Request 内容")
                    ),
                    List.of("owner", "repo", "title", "head", "base")
            )
    );

    static {
        Map<String, ConnectedAppTool> tools = new LinkedHashMap<>();
        for (ConnectedAppTool tool : ALL) {
            tools.put(tool.getName(), tool);
        }
        BY_NAME = Map.copyOf(tools);
    }

    private ConnectedAppTools() {
    }

    public static ConnectedAppTool find(String name) {
        return BY_NAME.get(name);
    }

    public static List<ConnectedAppTool> visibleFor(String scope) {
        List<ConnectedAppTool> visible = new ArrayList<>();
        for (ConnectedAppTool tool : ALL) {
            if ("write".equals(scope) || ("read".equals(scope) && tool.isReadOnly())) {
                visible.add(tool);
            }
        }
        return visible;
    }

    public static Map<String, Object> composioArguments(ConnectedAppTool tool, JsonNode input) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        switch (tool.getName()) {
            case "gmail_search_emails" -> {
                arguments.put("user_id", "me");
                arguments.put("query", string(input, "query"));
                arguments.put("max_results", integer(input, "max_results", 10));
                arguments.put("include_payload", false);
                arguments.put("verbose", false);
            }
            case "gmail_read_email" -> {
                arguments.put("user_id", "me");
                arguments.put("message_id", requiredString(input, "message_id"));
                arguments.put("format", "full");
            }
            case "gmail_read_thread" -> {
                arguments.put("user_id", "me");
                arguments.put("thread_id", requiredString(input, "thread_id"));
            }
            case "gmail_create_draft" -> {
                arguments.put("user_id", "me");
                putRecipients(arguments, input);
                putIfPresent(arguments, "subject", string(input, "subject"));
                arguments.put("body", requiredString(input, "body"));
                putIfPresent(arguments, "thread_id", string(input, "thread_id"));
            }
            case "gmail_send_email" -> {
                arguments.put("user_id", "me");
                putRecipients(arguments, input);
                arguments.put("subject", requiredString(input, "subject"));
                arguments.put("body", requiredString(input, "body"));
                List<String> cc = addresses(string(input, "cc"));
                if (!cc.isEmpty()) {
                    arguments.put("cc", cc);
                }
            }
            case "github_list_repositories" -> {
                arguments.put("page", integer(input, "page", 1));
                arguments.put("per_page", integer(input, "per_page", 30));
            }
            case "github_search_repositories" -> {
                arguments.put("q", requiredString(input, "query"));
                arguments.put("per_page", integer(input, "per_page", 30));
            }
            case "github_get_repository" -> {
                arguments.put("owner", requiredString(input, "owner"));
                arguments.put("repo", requiredString(input, "repo"));
            }
            case "github_create_issue" -> {
                arguments.put("owner", requiredString(input, "owner"));
                arguments.put("repo", requiredString(input, "repo"));
                arguments.put("title", requiredString(input, "title"));
                putIfPresent(arguments, "body", string(input, "body"));
            }
            case "github_create_pull_request" -> {
                arguments.put("owner", requiredString(input, "owner"));
                arguments.put("repo", requiredString(input, "repo"));
                arguments.put("title", requiredString(input, "title"));
                arguments.put("head", requiredString(input, "head"));
                arguments.put("base", requiredString(input, "base"));
                putIfPresent(arguments, "body", string(input, "body"));
            }
            default -> throw new IllegalArgumentException("未知的连接器工具");
        }
        return arguments;
    }

    private static ConnectedAppTool tool(
            String name,
            String app,
            String composioSlug,
            String description,
            boolean readOnly,
            Map<String, Object> properties,
            List<String> required
    ) {
        return new ConnectedAppTool(name, app, composioSlug, description, readOnly,
                Map.copyOf(properties), List.copyOf(required));
    }

    private static Map<String, Object> properties(Object... pairs) {
        Map<String, Object> properties = new LinkedHashMap<>();
        for (int index = 0; index < pairs.length; index += 2) {
            properties.put((String) pairs[index], pairs[index + 1]);
        }
        return properties;
    }

    private static Map<String, Object> text(String description) {
        return Map.of("type", "string", "description", description);
    }

    private static Map<String, Object> integer(String description, int minimum, int maximum) {
        return Map.of(
                "type", "integer",
                "minimum", minimum,
                "maximum", maximum,
                "description", description
        );
    }

    private static String string(JsonNode input, String name) {
        return input.path(name).asText("").trim();
    }

    private static String requiredString(JsonNode input, String name) {
        String value = string(input, name);
        if (value.isEmpty()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
        return value;
    }

    private static int integer(JsonNode input, String name, int fallback) {
        return input.path(name).isNumber() ? input.path(name).asInt() : fallback;
    }

    private static void putIfPresent(Map<String, Object> target, String name, String value) {
        if (!value.isEmpty()) {
            target.put(name, value);
        }
    }

    private static void putRecipients(Map<String, Object> target, JsonNode input) {
        List<String> recipients = addresses(requiredString(input, "to"));
        target.put("recipient_email", recipients.getFirst());
        if (recipients.size() > 1) {
            target.put("extra_recipients", recipients.subList(1, recipients.size()));
        }
    }

    private static List<String> addresses(String raw) {
        List<String> result = new ArrayList<>();
        for (String address : raw.split("[,;]")) {
            String value = address.trim();
            if (!value.isEmpty()) {
                result.add(value);
            }
        }
        if (result.isEmpty()) {
            throw new IllegalArgumentException("收件人不能为空");
        }
        return result;
    }
}
