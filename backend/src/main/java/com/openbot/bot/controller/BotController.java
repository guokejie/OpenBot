package com.openbot.bot.controller;

import java.util.List;

import com.openbot.bot.dto.CreateBotDto;
import com.openbot.bot.dto.UpdateBotDto;
import com.openbot.bot.service.BotService;
import com.openbot.bot.vo.BotVo;
import com.openbot.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/bots")
public class BotController {

    private final BotService botService;

    public BotController(BotService botService) {
        this.botService = botService;
    }

    @GetMapping
    public ApiResponse<List<BotVo>> list() {
        return ApiResponse.success(botService.list().stream().map(BotVo::from).toList());
    }

    @GetMapping("/{id}")
    public ApiResponse<BotVo> get(@PathVariable String id) {
        return ApiResponse.success(BotVo.from(botService.get(id)));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<BotVo> create(
            @Valid @RequestBody CreateBotDto body) {
        return ApiResponse.success(BotVo.from(botService.create(body)));
    }

    @PatchMapping("/{id}")
    public ApiResponse<BotVo> update(
            @PathVariable String id,
            @Valid @RequestBody UpdateBotDto body) {
        return ApiResponse.success(BotVo.from(botService.update(id, body)));
    }

    @PutMapping("/{id}/coordinator")
    public ApiResponse<List<BotVo>> setCoordinator(@PathVariable String id) {
        return ApiResponse.success(botService.setCoordinator(id, true).stream().map(BotVo::from).toList());
    }

    @DeleteMapping("/{id}/coordinator")
    public ApiResponse<List<BotVo>> clearCoordinator(@PathVariable String id) {
        return ApiResponse.success(botService.setCoordinator(id, false).stream().map(BotVo::from).toList());
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Boolean> delete(@PathVariable String id) {
        botService.delete(id);
        return ApiResponse.success(true);
    }
}
