package com.openbot.chat.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import com.openbot.bot.domain.BotRecord;
import org.junit.jupiter.api.Test;

class BotPromptAssemblerTest {

    @Test
    void includesTheBotSoulAsStandingInstructions() {
        BotRecord bot = new BotRecord(
                "bot-1",
                "前端工程师",
                "帮助维护前端项目",
                "先阅读现有代码，再进行修改。\n回答时说明关键取舍。",
                "clay-01",
                "#efefec",
                "codex",
                "gpt-5.3-codex",
                false,
                false,
                Map.of(),
                1,
                1
        );

        String instructions = BotPromptAssembler.developerInstructions(bot);

        assertThat(instructions)
                .contains("You are the OpenBot agent named \"前端工程师\".")
                .contains("Profile summary: 帮助维护前端项目")
                .contains("Standing instructions:\n先阅读现有代码，再进行修改。\n回答时说明关键取舍。")
                .contains("Use tools when they help complete the task.");
    }

    @Test
    void keepsTheLegacyDescriptionWhenSoulIsBlank() {
        BotRecord bot = new BotRecord(
                "bot-1",
                "测试 Bot",
                "帮助检查项目",
                "clay-01",
                "#efefec",
                "codex",
                "gpt-5.3-codex",
                1,
                1
        );

        assertThat(BotPromptAssembler.developerInstructions(bot))
                .contains("Profile summary: 帮助检查项目")
                .doesNotContain("Standing instructions:");
    }
}
