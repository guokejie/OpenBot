package com.openbot.chat.workspace;

import com.openbot.common.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/bots/{botId}/threads/{threadId}/workspace")
public class WorkspaceController {

    private final WorkspaceService workspace;

    public WorkspaceController(WorkspaceService workspace) {
        this.workspace = workspace;
    }

    @GetMapping
    public ApiResponse<WorkspaceDirectoryVo> list(
            @PathVariable String botId,
            @PathVariable String threadId,
            @RequestParam(name = "path", defaultValue = "") String path) {
        return ApiResponse.success(workspace.list(botId, threadId, path));
    }

    @GetMapping("/file")
    public ApiResponse<WorkspaceFileVo> file(
            @PathVariable String botId,
            @PathVariable String threadId,
            @RequestParam(name = "path") String path) {
        return ApiResponse.success(workspace.file(botId, threadId, path));
    }
}
