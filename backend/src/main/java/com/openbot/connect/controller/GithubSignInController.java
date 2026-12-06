package com.openbot.connect.controller;

import java.util.List;

import com.openbot.common.ApiResponse;
import com.openbot.connect.domain.ConnectorException;
import com.openbot.connect.domain.GithubSignInSession;
import com.openbot.connect.dto.GithubRepositoryDto;
import com.openbot.connect.dto.GithubTokenDto;
import com.openbot.connect.service.GithubSignInService;
import com.openbot.connect.vo.GithubSignInVo;
import com.openbot.connect.vo.GithubRepositoryVo;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/github/sign-in")
public class GithubSignInController {

    private static final String SESSION_KEY = GithubSignInController.class.getName();
    private final GithubSignInService signIn;

    public GithubSignInController(GithubSignInService signIn) {
        this.signIn = signIn;
    }

    @GetMapping
    public ApiResponse<GithubSignInVo> status(HttpSession session) {
        return ApiResponse.success(GithubSignInVo.from(signIn.status(getSession(session))));
    }

    @PostMapping("/start")
    public ApiResponse<GithubSignInVo> start(HttpSession session) {
        return ApiResponse.success(GithubSignInVo.from(signIn.start(getSession(session))));
    }

    @PostMapping("/poll")
    public ApiResponse<GithubSignInVo> poll(HttpSession session) {
        return ApiResponse.success(GithubSignInVo.from(signIn.poll(getSession(session))));
    }

    @PostMapping("/cancel")
    public ApiResponse<GithubSignInVo> cancel(HttpSession session) {
        return ApiResponse.success(GithubSignInVo.from(signIn.cancel(getSession(session))));
    }

    @PostMapping("/sign-out")
    public ApiResponse<GithubSignInVo> signOut(HttpSession session) {
        return ApiResponse.success(GithubSignInVo.from(signIn.disconnect(getSession(session))));
    }

    @PostMapping("/token")
    public ApiResponse<GithubSignInVo> saveToken(HttpSession session,
            @Valid @RequestBody GithubTokenDto body) {
        return ApiResponse.success(GithubSignInVo.from(signIn.saveToken(getSession(session), body.getToken())));
    }

    @GetMapping("/repositories")
    public ApiResponse<List<GithubRepositoryVo>> repositories(HttpSession session,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "50") int perPage) {
        List<GithubRepositoryDto> repositories = signIn.repositories(getSession(session), page, perPage);
        return ApiResponse.success(repositories.stream().map(GithubRepositoryVo::from).toList());
    }

    @ExceptionHandler(ConnectorException.class)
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

    private GithubSignInSession getSession(HttpSession session) {
        synchronized (session) {
            GithubSignInSession signInSession = (GithubSignInSession) session.getAttribute(SESSION_KEY);
            if (signInSession == null) {
                signInSession = new GithubSignInSession();
                session.setAttribute(SESSION_KEY, signInSession);
            }
            return signInSession;
        }
    }
}
