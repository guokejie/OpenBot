package com.openbot.bot.controller;

import java.util.List;

import com.openbot.bot.dto.CreateBotDto;
import com.openbot.bot.dto.UpdateBotDto;
import com.openbot.bot.repository.BotMemoryStore;
import com.openbot.bot.service.BotService;
import com.openbot.bot.vo.BotVo;
import com.openbot.chat.repository.ChatRepository;
import com.openbot.common.ApiResponse;
import com.openbot.schedule.repository.ScheduledTaskRepository;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/bots")
public class BotController {

    private final BotService bots;
    private final ChatRepository chats;
    private final BotMemoryStore memory;
    private final ScheduledTaskRepository schedules;

    public BotController(
            BotService bots,
            ChatRepository chats,
            BotMemoryStore memory,
            ScheduledTaskRepository schedules
    ) {
        this.bots = bots;
        this.chats = chats;
        this.memory = memory;
        this.schedules = schedules;
    }

    @GetMapping
    public ApiResponse<List<BotVo>> list() {
        return ApiResponse.success(bots.list().stream().map(BotVo::from).toList());
    }

    @GetMapping("/{id}")
    public ApiResponse<BotVo> get(@PathVariable String id) {
        return ApiResponse.success(BotVo.from(bots.get(id)));
    }

    @PostMapping
    public ApiResponse<BotVo> create(
            @Valid @RequestBody CreateBotDto body,
            HttpServletResponse response) {
        response.setStatus(HttpStatus.CREATED.value());
        return ApiResponse.success(BotVo.from(bots.create(body)));
    }

    @PatchMapping("/{id}")
    public ApiResponse<BotVo> update(
            @PathVariable String id,
            @Valid @RequestBody UpdateBotDto body) {
        return ApiResponse.success(BotVo.from(bots.update(id, body)));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Boolean> delete(@PathVariable String id) {
        bots.delete(id);
        schedules.deleteForBot(id);
        chats.deleteForBot(id);
        memory.delete(id);
        return ApiResponse.success(true);
    }
}
