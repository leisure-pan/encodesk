package com.echodesk.common;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 统一响应结构。
 * code 表达业务语义，message 可直接展示，details 只在失败时出现，trace_id 与日志一一对应。
 */
public record ApiResponse<T>(
        String code,
        String message,
        T data,
        @JsonInclude(JsonInclude.Include.NON_NULL) Object details,
        String traceId) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>("OK", "success", data, null, TraceContext.current());
    }

    public static <T> ApiResponse<T> ok(String message, T data) {
        return new ApiResponse<>("OK", message, data, null, TraceContext.current());
    }

    public static <T> ApiResponse<T> fail(ErrorCode code, String message, Object details) {
        return new ApiResponse<>(code.name(), message, null, details, TraceContext.current());
    }
}
