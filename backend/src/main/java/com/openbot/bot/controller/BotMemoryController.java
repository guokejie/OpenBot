package com.openbot.bot.controller;

import com.openbot.bot.domain.BotException;
import com.openbot.bot.domain.BotMemory;
import com.openbot.bot.domain.MemoryJournalEntry;
import com.openbot.bot.domain.MemoryTopic;
import com.openbot.bot.repository.BotMemoryStore;
import com.openbot.bot.service.BotService;
import com.openbot.chat.domain.ChatException;
import com.openbot.common.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/bots/{botId}/memory")
public class BotMemoryController {

    private final BotService bots;
    private final BotMemoryStore memory;

    public BotMemoryController(BotService bots, BotMemoryStore memory) {
        this.bots = bots;
        this.memory = memory;
    }

    @GetMapping
    public ApiResponse<BotMemory> get(@PathVariable String botId) {
        requireBot(botId);
        return ApiResponse.success(memory.get(botId));
    }

    @PutMapping
    public ApiResponse<BotMemory> replace(@PathVariable String botId, @Valid @RequestBody SaveNotes body) {
        requireBot(botId);
        return ApiResponse.success(memory.replace(botId, body.getText(), body.getRevision()));
    }

    @PatchMapping
    public ApiResponse<BotMemory> enable(@PathVariable String botId, @Valid @RequestBody SetEnabled body) {
        requireBot(botId);
        return ApiResponse.success(memory.setEnabled(botId, body.getEnabled()));
    }

    @PatchMapping("/auto-capture")
    public ApiResponse<BotMemory> autoCapture(
            @PathVariable String botId,
            @Valid @RequestBody SetAutoCapture body
    ) {
        requireBot(botId);
        return ApiResponse.success(memory.setAutoCapture(botId, body.getAutoCapture()));
    }

    @GetMapping("/topics/{name}")
    public ApiResponse<MemoryTopic> topic(@PathVariable String botId, @PathVariable String name) {
        requireBot(botId);
        return ApiResponse.success(memory.topic(botId, name));
    }

    @PutMapping("/topics/{name}")
    public ApiResponse<MemoryTopic> saveTopic(
            @PathVariable String botId,
            @PathVariable String name,
            @Valid @RequestBody SaveTopic body
    ) {
        requireBot(botId);
        return ApiResponse.success(memory.writeTopic(
                botId,
                name,
                body.getTitle(),
                body.getText(),
                "person",
                body.getRevision()
        ));
    }

    @DeleteMapping("/topics/{name}")
    public ApiResponse<Boolean> deleteTopic(@PathVariable String botId, @PathVariable String name) {
        requireBot(botId);
        memory.deleteTopic(botId, name, "person");
        return ApiResponse.success(true);
    }

    @GetMapping("/journal")
    public ApiResponse<List<MemoryJournalEntry>> journal(@PathVariable String botId) {
        requireBot(botId);
        return ApiResponse.success(memory.journal(botId));
    }

    @PostMapping("/journal/{entryId}/revert")
    public ApiResponse<BotMemory> revert(@PathVariable String botId, @PathVariable String entryId) {
        requireBot(botId);
        return ApiResponse.success(memory.revert(botId, entryId));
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
    public static final class SaveNotes {

        @NotNull(message = "请提供记忆内容。")
        private String text;

        @NotNull(message = "请提供记忆版本。")
        @Pattern(regexp = "[a-f0-9]{64}", message = "记忆版本无效。")
        private String revision;
    }

    @Getter
    @Setter
    public static final class SetEnabled {

        @NotNull(message = "请提供记忆开关状态。")
        private Boolean enabled;
    }

    @Getter
    @Setter
    public static final class SetAutoCapture {

        @NotNull(message = "请提供自动提炼开关状态。")
        private Boolean autoCapture;
    }

    @Getter
    @Setter
    public static final class SaveTopic {

        @NotNull(message = "请提供主题标题。")
        private String title;

        @NotNull(message = "请提供主题内容。")
        private String text;

        private String revision;
    }
}
