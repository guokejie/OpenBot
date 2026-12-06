package com.openbot.chat.controller;

import java.util.List;

import com.openbot.chat.dto.CreateThreadDto;
import com.openbot.chat.dto.UpdateThreadDto;
import com.openbot.chat.service.ChatService;
import com.openbot.chat.vo.ChatThreadSummaryVo;
import com.openbot.chat.vo.ChatThreadVo;
import com.openbot.common.ApiResponse;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/bots/{botId}/threads")
public class ConversationController {

    private final ChatService chats;

    public ConversationController(ChatService chats) {
        this.chats = chats;
    }

    @GetMapping
    public ApiResponse<List<ChatThreadSummaryVo>> list(
            @PathVariable String botId,
            @RequestParam(name = "archived", defaultValue = "false") boolean archived) {
        return ApiResponse.success(chats.threads(botId, archived).stream()
                .map(ChatThreadSummaryVo::from)
                .toList());
    }

    @PostMapping
    public ApiResponse<ChatThreadVo> create(
            @PathVariable String botId,
            @Valid @RequestBody(required = false) CreateThreadDto body,
            HttpServletResponse response) {
        response.setStatus(HttpStatus.CREATED.value());
        return ApiResponse.success(ChatThreadVo.from(
                chats.create(botId, body == null ? new CreateThreadDto() : body)
        ));
    }

    @GetMapping("/{threadId}")
    public ApiResponse<ChatThreadVo> get(
            @PathVariable String botId,
            @PathVariable String threadId) {
        return ApiResponse.success(ChatThreadVo.from(chats.thread(botId, threadId)));
    }

    @PatchMapping("/{threadId}")
    public ApiResponse<ChatThreadSummaryVo> update(
            @PathVariable String botId,
            @PathVariable String threadId,
            @Valid @RequestBody UpdateThreadDto body) {
        return ApiResponse.success(ChatThreadSummaryVo.from(chats.update(botId, threadId, body)));
    }

    @DeleteMapping("/{threadId}")
    public ApiResponse<Boolean> delete(
            @PathVariable String botId,
            @PathVariable String threadId) {
        chats.delete(botId, threadId);
        return ApiResponse.success(true);
    }
}
