package com.openbot.chat.controller;

import com.openbot.chat.service.SpendingService;
import com.openbot.chat.vo.SpendingVo;
import com.openbot.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class SpendingController {

    private final SpendingService spending;

    @GetMapping("/api/usage/spending")
    public ApiResponse<SpendingVo> spending(
            @RequestParam(defaultValue = "7d") String period,
            @RequestParam(defaultValue = "UTC") String timezone
    ) {
        return ApiResponse.success(spending.report(period, timezone));
    }

    @GetMapping("/api/usage/spending/runs")
    public ApiResponse<SpendingVo.RunPage> runs(
            @RequestParam(defaultValue = "7d") String period,
            @RequestParam(defaultValue = "UTC") String timezone,
            @RequestParam(defaultValue = "0") int offset,
            @RequestParam(defaultValue = "20") int limit
    ) {
        return ApiResponse.success(spending.runs(period, timezone, offset, limit));
    }

    @GetMapping("/api/usage/spending.csv")
    public ResponseEntity<String> csv(
            @RequestParam(defaultValue = "7d") String period,
            @RequestParam(defaultValue = "UTC") String timezone
    ) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=openbot-spending.csv")
                .body("\uFEFF" + spending.csv(period, timezone));
    }
}
