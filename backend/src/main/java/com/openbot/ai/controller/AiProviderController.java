package com.openbot.ai.controller;

import com.openbot.ai.service.AiProviderService;
import com.openbot.ai.vo.AiAuthVo;
import com.openbot.ai.vo.AiProviderListVo;
import com.openbot.common.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai/providers")
public class AiProviderController {

    private final AiProviderService providers;

    public AiProviderController(AiProviderService providers) {
        this.providers = providers;
    }

    @GetMapping
    public ApiResponse<AiProviderListVo> list(
            @RequestParam(defaultValue = "false") boolean fresh) {
        return ApiResponse.success(AiProviderListVo.from(providers.describe(fresh)));
    }

    @PostMapping("/{id}/check")
    public ApiResponse<AiProviderListVo> check(@PathVariable String id) {
        return ApiResponse.success(AiProviderListVo.from(providers.check(id)));
    }

    @PostMapping("/{id}/refresh-models")
    public ApiResponse<AiProviderListVo> refreshModels(@PathVariable String id) {
        return ApiResponse.success(AiProviderListVo.from(providers.refreshModels(id)));
    }

    @PostMapping("/{id}/auth/start")
    public ApiResponse<AiAuthVo> startAuth(@PathVariable String id) {
        return ApiResponse.success(AiAuthVo.from(providers.startAuth(id)));
    }

    @GetMapping("/{id}/auth/status")
    public ApiResponse<AiAuthVo> authStatus(
            @PathVariable String id,
            @RequestParam String flowId) {
        return ApiResponse.success(AiAuthVo.from(providers.authStatus(id, flowId)));
    }

    @PostMapping("/{id}/auth/cancel")
    public ApiResponse<AiAuthVo> cancelAuth(
            @PathVariable String id,
            @RequestParam String flowId) {
        return ApiResponse.success(AiAuthVo.from(providers.cancelAuth(id, flowId)));
    }

    @PostMapping("/{id}/auth/sign-out")
    public ApiResponse<AiProviderListVo> signOut(@PathVariable String id) {
        return ApiResponse.success(AiProviderListVo.from(providers.signOut(id)));
    }
}
