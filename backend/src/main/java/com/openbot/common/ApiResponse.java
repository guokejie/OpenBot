package com.openbot.common;

import lombok.Getter;

@Getter
public final class ApiResponse<T> {

    private static final int SUCCESS_CODE = 0;

    private final int code;
    private final String message;
    private final T data;

    private ApiResponse(int code, String message, T data) {
        this.code = code;
        this.message = message;
        this.data = data;
    }

    public static <T> ApiResponse<T> success(T data) {
        return new ApiResponse<>(SUCCESS_CODE, "OK", data);
    }

    public static <T> ApiResponse<T> failure(int code, String message) {
        if (code == SUCCESS_CODE) {
            throw new IllegalArgumentException("Failure code must be non-zero");
        }
        return new ApiResponse<>(code, message, null);
    }
}
