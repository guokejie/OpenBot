package com.openbot.bot.controller;

import java.util.List;

import com.openbot.bot.domain.BotException;
import com.openbot.bot.domain.BotSkill;
import com.openbot.bot.domain.BotSkillSummary;
import com.openbot.bot.repository.BotSkillStore;
import com.openbot.bot.service.BotService;
import com.openbot.chat.domain.ChatException;
import com.openbot.common.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/bots/{botId}/skills")
public class BotSkillController {

    private final BotService bots;
    private final BotSkillStore skills;

    public BotSkillController(BotService bots, BotSkillStore skills) {
        this.bots = bots;
        this.skills = skills;
    }

    @GetMapping
    public ApiResponse<List<BotSkillSummary>> list(@PathVariable String botId) {
        requireBot(botId);
        return ApiResponse.success(skills.list(botId));
    }

    @GetMapping("/{name}")
    public ApiResponse<BotSkill> get(@PathVariable String botId, @PathVariable String name) {
        requireBot(botId);
        return ApiResponse.success(skills.get(botId, name));
    }

    @PutMapping("/{name}")
    public ApiResponse<BotSkill> save(
            @PathVariable String botId,
            @PathVariable String name,
            @Valid @RequestBody SaveSkill body
    ) {
        requireBot(botId);
        return ApiResponse.success(skills.save(
                botId,
                name,
                body.getText(),
                Boolean.TRUE.equals(body.getEnabled()),
                body.getRevision(),
                body.getSource()
        ));
    }

    @PatchMapping("/{name}")
    public ApiResponse<BotSkill> enable(
            @PathVariable String botId,
            @PathVariable String name,
            @Valid @RequestBody SetEnabled body
    ) {
        requireBot(botId);
        return ApiResponse.success(skills.setEnabled(botId, name, body.getEnabled()));
    }

    @DeleteMapping("/{name}")
    public ApiResponse<Boolean> delete(@PathVariable String botId, @PathVariable String name) {
        requireBot(botId);
        skills.delete(botId, name);
        return ApiResponse.success(true);
    }

    private void requireBot(String botId) {
        try {
            bots.get(botId);
        } catch (BotException exception) {
            if (exception.getReason() == BotException.Reason.NOT_FOUND) {
                throw new ChatException(ChatException.Reason.NOT_FOUND, exception.getMessage());
            }
            throw exception;
        }
    }

    @Getter
    @Setter
    public static final class SaveSkill {

        @NotNull(message = "请提供 SKILL.md 内容。")
        private String text;

        private Boolean enabled = false;
        private String revision;
        private String source;
    }

    @Getter
    @Setter
    public static final class SetEnabled {

        @NotNull(message = "请提供 Skill 开关状态。")
        private Boolean enabled;
    }
}
