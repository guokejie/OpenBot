package com.openbot.common.validation;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.Map;
import com.openbot.bot.dto.CreateBotDto;
import com.openbot.bot.domain.BotRecord;
import com.openbot.chat.dto.ApprovalDecisionDto;
import com.openbot.chat.dto.CreateThreadDto;
import com.openbot.chat.dto.SendMessageDto;
import com.openbot.chat.domain.ChatThreadRecord;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ValidationAnnotationTest {

    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        validator = Validation.buildDefaultValidatorFactory().getValidator();
    }

    @Test
    void rejectsBlankAndOversizedMessages() {
        SendMessageDto blank = new SendMessageDto();
        blank.setText("  ");
        assertThat(validator.validate(blank))
                .extracting(violation -> violation.getMessage())
                .contains("消息不能为空");

        SendMessageDto oversized = new SendMessageDto();
        oversized.setText("a".repeat(20_001));
        assertThat(validator.validate(oversized))
                .extracting(violation -> violation.getMessage())
                .contains("消息不能超过 20000 个字符");
    }

    @Test
    void requiresAnApprovalDecisionAndRequestId() {
        ApprovalDecisionDto approval = new ApprovalDecisionDto();
        assertThat(validator.validate(approval))
                .extracting(violation -> violation.getMessage())
                .containsExactlyInAnyOrder("审批请求 ID 不能为空", "必须选择允许或拒绝");
    }

    @Test
    void validatesBotIdentityAndOptionalColorFormat() {
        CreateBotDto bot = new CreateBotDto();
        bot.setName(" ");
        bot.setColor("green");

        assertThat(validator.validate(bot))
                .extracting(violation -> violation.getMessage())
                .contains("Bot 名称不能为空", "Bot 颜色必须是六位十六进制颜色");

        bot.setName("测试 Bot");
        bot.setColor("#efefec");
        assertThat(validator.validate(bot)).isEmpty();
    }

    @Test
    void keepsConversationFieldsOptionalButBoundsTheirLength() {
        CreateThreadDto thread = new CreateThreadDto();
        assertThat(validator.validate(thread)).isEmpty();

        thread.setTitle("a".repeat(81));
        assertThat(validator.validate(thread))
                .extracting(violation -> violation.getMessage())
                .containsExactly("对话标题不能超过 80 个字符");
    }

    @Test
    void appliesTheSameFieldRulesToDomainObjects() {
        BotRecord bot = new BotRecord(
                "bot-1",
                " ",
                "帮助测试",
                "🤖",
                "green",
                null,
                null,
                1,
                1
        );
        assertThat(validator.validate(bot))
                .extracting(violation -> violation.getMessage())
                .contains("Bot 名称不能为空", "Bot 颜色必须是六位十六进制颜色");

        ChatThreadRecord thread = new ChatThreadRecord(
                "thread-1",
                "bot-1",
                "a".repeat(81),
                null,
                null,
                false,
                1,
                1
        );
        assertThat(validator.validate(thread))
                .extracting(violation -> violation.getMessage())
                .containsExactly("对话标题不能超过 80 个字符");
    }

    @Test
    void validatesConnectedAppScopesInTheRequestAndDomainModel() {
        CreateBotDto request = new CreateBotDto();
        request.setName("应用 Bot");
        request.setConnectorScopes(Map.of("gmail", "admin"));
        assertThat(validator.validate(request))
                .extracting(violation -> violation.getMessage())
                .contains("连接器权限必须是 read 或 write");

        BotRecord domain = new BotRecord(
                "bot-1",
                "应用 Bot",
                "",
                "🤖",
                "#efefec",
                null,
                null,
                false,
                true,
                Map.of("unknown", "read"),
                1,
                1
        );
        assertThat(validator.validate(domain))
                .extracting(violation -> violation.getMessage())
                .contains("不支持这个连接器权限");
    }

    @Test
    void limitsSoulByUtf8Bytes() {
        CreateBotDto request = new CreateBotDto();
        request.setName("指令 Bot");
        request.setSoul("你".repeat(8_001));
        assertThat(validator.validate(request))
                .extracting(violation -> violation.getMessage())
                .contains("Bot 指令不能超过 24000 字节");

        request.setSoul("你".repeat(8_000));
        assertThat(validator.validate(request)).isEmpty();
    }
}
