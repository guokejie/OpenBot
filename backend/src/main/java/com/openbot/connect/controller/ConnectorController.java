package com.openbot.connect.controller;

import com.openbot.common.ApiResponse;
import com.openbot.connect.domain.ConnectorException;
import com.openbot.connect.service.ConnectorCatalogService;
import com.openbot.connect.service.ConnectorService;
import com.openbot.connect.vo.ConnectorAuthorizationVo;
import com.openbot.connect.vo.ConnectorCatalogVo;
import com.openbot.connect.vo.ConnectorConnectedVo;
import com.openbot.connect.vo.ConnectorInventoryVo;
import com.openbot.connect.vo.ConnectorStatusVo;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/connectors")
public class ConnectorController {

    private final ConnectorService connectors;
    private final ConnectorCatalogService catalogService;

    public ConnectorController(ConnectorService connectors, ConnectorCatalogService catalogService) {
        this.connectors = connectors;
        this.catalogService = catalogService;
    }

    @GetMapping("/catalog")
    public ApiResponse<ConnectorCatalogVo> catalog() {
        return ApiResponse.success(ConnectorCatalogVo.from(catalogService.catalog()));
    }

    @GetMapping("/connected")
    public ApiResponse<ConnectorConnectedVo> connected() {
        return ApiResponse.success(ConnectorConnectedVo.from(connectors.connectedAccounts()));
    }

    @GetMapping
    public ApiResponse<ConnectorInventoryVo> list() {
        ConnectorInventoryVo inventory = ConnectorInventoryVo.from(connectors.list());
        return ApiResponse.success(inventory);
    }

    @GetMapping("/status")
    public ApiResponse<ConnectorStatusVo> status() {
        return ApiResponse.success(ConnectorStatusVo.from(connectors.status()));
    }

    @PostMapping("/session/ensure")
    public ApiResponse<ConnectorStatusVo> ensureSession() {
        return ApiResponse.success(ConnectorStatusVo.from(connectors.ensureSession()));
    }

    @PostMapping("/{provider}/authorize")
    public ApiResponse<ConnectorAuthorizationVo> authorize(@PathVariable String provider) {
        ConnectorAuthorizationVo authorization = ConnectorAuthorizationVo.from(
                connectors.authorize(provider));
        return ApiResponse.success(authorization);
    }

    @GetMapping("/callback")
    public void callback(
            @RequestParam(name = "session_uri", defaultValue = "") String sessionUri,
            HttpServletResponse response
    ) {
        boolean completed = false;
        try {
            connectors.completeAuthorization(sessionUri);
            completed = true;
        } catch (ConnectorException exception) {
            // The session URI is sensitive and must stay out of the response.
        }
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader(HttpHeaders.LOCATION, "/api/connectors/result?ok=" + completed);
        response.setStatus(HttpStatus.SEE_OTHER.value());
    }

    @GetMapping(value = "/result", produces = "text/plain;charset=UTF-8")
    public String result(@RequestParam(defaultValue = "false") boolean ok) {
        return ok ? "连接成功。请关闭此页并返回 OpenBot。" : "连接未完成。请返回 OpenBot 并重新发起授权。";
    }

    @DeleteMapping("/{provider}/accounts/{id}")
    public ApiResponse<Void> disconnect(@PathVariable String provider, @PathVariable String id) {
        connectors.disconnect(provider, id);
        return ApiResponse.success(null);
    }

    @org.springframework.web.bind.annotation.ExceptionHandler(ConnectorException.class)
    public ApiResponse<Void> failure(ConnectorException exception, HttpServletResponse response) {
        HttpStatus status = switch (exception.getReason()) {
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case NOT_CONFIGURED -> HttpStatus.SERVICE_UNAVAILABLE;
            case UPSTREAM -> HttpStatus.BAD_GATEWAY;
        };
        response.setStatus(status.value());
        return ApiResponse.failure(status.value(), exception.getMessage());
    }
}
