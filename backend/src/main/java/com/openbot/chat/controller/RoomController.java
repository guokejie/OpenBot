package com.openbot.chat.controller;

import java.util.List;

import com.openbot.chat.domain.ProjectRoom;
import com.openbot.chat.domain.ProjectRoom.View;
import com.openbot.chat.service.RoomService;
import com.openbot.common.ApiResponse;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/rooms")
public class RoomController {

    private final RoomService rooms;

    @GetMapping
    public ApiResponse<List<ProjectRoom>> list() {
        return ApiResponse.success(rooms.list());
    }

    @PostMapping
    public ApiResponse<ProjectRoom> create(@RequestBody Settings input) {
        return ApiResponse.success(save(null, input));
    }

    @PutMapping("/{id}")
    public ApiResponse<ProjectRoom> update(@PathVariable String id, @RequestBody Settings input) {
        return ApiResponse.success(save(id, input));
    }

    @GetMapping("/{id}")
    public ApiResponse<View> view(@PathVariable String id, @RequestParam(required = false) Long before) {
        return ApiResponse.success(rooms.view(id, before));
    }

    @PostMapping("/{id}/messages")
    public ApiResponse<View> send(@PathVariable String id, @RequestBody Message input) {
        return ApiResponse.success(rooms.send(id, input.getClientId(), input.getText(), input.getTargetBotIds()));
    }

    @PostMapping("/{id}/messages/{requestId}/stop")
    public ApiResponse<View> stop(@PathVariable String id, @PathVariable String requestId) {
        return ApiResponse.success(rooms.stop(id, requestId));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Boolean> delete(@PathVariable String id) {
        rooms.delete(id);
        return ApiResponse.success(true);
    }

    private ProjectRoom save(String id, Settings input) {
        return rooms.save(id, input.getName(), input.getMemberIds(), input.getDefaultBotId(), input.getWorkspacePath());
    }

    @Getter
    @Setter
    public static final class Settings {
        private String name;
        private List<String> memberIds;
        private String defaultBotId;
        private String workspacePath;
    }

    @Getter
    @Setter
    public static final class Message {
        private String clientId;
        private String text;
        private List<String> targetBotIds;
    }
}
