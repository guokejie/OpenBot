package com.openbot.chat.runtime;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.openbot.chat.domain.AgentQuestion;

final class CodexQuestions {

    private CodexQuestions() {
    }

    static List<AgentQuestion> parse(JsonNode nodes) {
        if (!nodes.isArray() || nodes.isEmpty() || nodes.size() > AgentQuestion.MAX_QUESTIONS) {
            throw new IllegalArgumentException("Codex 追问需要包含 1 至 10 个问题");
        }
        Set<String> ids = new HashSet<>();
        List<AgentQuestion> questions = new ArrayList<>();
        for (JsonNode node : nodes) {
            String id = node.path("id").textValue();
            String question = node.path("question").textValue();
            if (id == null || id.isBlank() || id.length() > 128 || !ids.add(id)
                    || question == null || question.isBlank()) {
                throw new IllegalArgumentException("Codex 追问缺少有效的问题或问题 ID");
            }
            if (node.path("isSecret").asBoolean(false)) {
                throw new IllegalArgumentException("OpenBot 聊天不支持收集机密答案");
            }

            List<AgentQuestion.Option> options = options(node.path("options"));
            questions.add(new AgentQuestion(
                    id,
                    node.path("header").asText(""),
                    question,
                    options,
                    options.isEmpty() || node.path("isOther").asBoolean(false)
            ));
        }
        return List.copyOf(questions);
    }

    static List<AgentQuestion> parseAsync(JsonNode nodes) {
        if (!nodes.isArray() || nodes.isEmpty() || nodes.size() > AgentQuestion.MAX_QUESTIONS) {
            return List.of();
        }
        List<AgentQuestion> questions = new ArrayList<>();
        for (JsonNode node : nodes) {
            String title = node.path("title").asText("").strip();
            if (title.isEmpty()) {
                continue;
            }
            Set<String> labels = new HashSet<>();
            List<AgentQuestion.Option> options = new ArrayList<>();
            for (JsonNode option : node.path("options")) {
                String label = option.asText("").strip();
                if (!label.isEmpty() && label.length() <= AgentQuestion.MAX_ANSWER_LENGTH && labels.add(label)) {
                    options.add(new AgentQuestion.Option(label, ""));
                }
            }
            questions.add(new AgentQuestion(Integer.toString(questions.size() + 1), "", title, List.copyOf(options), true));
        }
        return List.copyOf(questions);
    }

    private static List<AgentQuestion.Option> options(JsonNode nodes) {
        if (nodes.isNull() || nodes.isMissingNode()) {
            return List.of();
        }
        if (!nodes.isArray()) {
            throw new IllegalArgumentException("Codex 追问选项格式无效");
        }
        Set<String> labels = new HashSet<>();
        List<AgentQuestion.Option> options = new ArrayList<>();
        for (JsonNode node : nodes) {
            String label = node.path("label").asText("").strip();
            if (label.isEmpty() || label.length() > AgentQuestion.MAX_ANSWER_LENGTH || !labels.add(label)) {
                throw new IllegalArgumentException("Codex 追问包含无效或重复的选项");
            }
            options.add(new AgentQuestion.Option(label, node.path("description").asText("")));
        }
        return List.copyOf(options);
    }
}
