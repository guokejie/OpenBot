package com.openbot.bot.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.nio.file.Path;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openbot.bot.domain.BotRecord;
import com.openbot.bot.repository.BotSkillStore;
import com.openbot.bot.service.BotService;
import com.openbot.bot.service.BotSkillTool;
import com.openbot.common.http.ApiValidationExceptionHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class BotSkillControllerTest {

    @TempDir
    Path temp;

    @Test
    void botCanProposeAReviewableSkillAndThePersonCanEnableIt() throws Exception {
        ObjectMapper json = new ObjectMapper();
        BotService bots = mock(BotService.class);
        when(bots.get("bot-1")).thenReturn(new BotRecord(
                "bot-1", "测试 Bot", "", "", "🤖", "#e7ebf7",
                "codex", "gpt-6.2-sol", false, false, Map.of(), 1, 1
        ));
        BotSkillStore store = new BotSkillStore(temp.toString());
        BotSkillTool tool = new BotSkillTool(store, "8080");
        MockMvc http = MockMvcBuilders.standaloneSetup(
                new BotSkillController(bots, store),
                new BotSkillMcpController(tool)
        ).setControllerAdvice(new ApiValidationExceptionHandler()).build();
        String mcp = URI.create(tool.open("bot-1", () -> true).getUrl()).getPath();
        String skill = "---\nname: weekly-report\ndescription: 生成销售周报\n---\n\n# 步骤\n\n按实收金额汇总。\n";

        http.perform(post(mcp).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                        "jsonrpc", "2.0",
                        "id", 1,
                        "method", "tools/call",
                        "params", Map.of(
                                "name", "skill_manage",
                                "arguments", Map.of("action", "create", "skill_md", skill)
                        )
                ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.isError").value(false));
        assertThat(store.list("bot-1").getFirst().isEnabled()).isFalse();

        http.perform(patch("/api/bots/bot-1/skills/weekly-report")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true));
        assertThat(store.forPrompt("bot-1")).contains("按实收金额汇总");

        http.perform(get("/api/bots/bot-1/skills/weekly-report"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("weekly-report"))
                .andExpect(jsonPath("$.data.text").value(skill));
        http.perform(put("/api/bots/bot-1/skills/weekly-report")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "text", skill.replace("实收金额", "订单金额"),
                                "enabled", true,
                                "revision", store.get("bot-1", "weekly-report").getRevision()
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.body").value(org.hamcrest.Matchers.containsString("订单金额")));
    }
}
