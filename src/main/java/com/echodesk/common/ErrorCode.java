package com.echodesk.common;

import org.springframework.http.HttpStatus;

/**
 * 业务错误码。与《接口文档》2.4 错误码表一一对应。
 */
public enum ErrorCode {

    INVALID_PARAM(HttpStatus.BAD_REQUEST, "参数不合法"),
    INVALID_REQUEST_ID(HttpStatus.BAD_REQUEST, "request_id 格式不合法"),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "未登录或会话不存在"),
    TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "登录状态已过期"),
    FORBIDDEN_ROLE(HttpStatus.FORBIDDEN, "当前角色无权执行该操作"),
    NOT_TICKET_OWNER(HttpStatus.FORBIDDEN, "只有当前处理人可以操作该记录"),
    TICKET_NOT_FOUND(HttpStatus.NOT_FOUND, "记录不存在"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "资源不存在"),
    REQUEST_ID_CONFLICT(HttpStatus.CONFLICT, "相同 request_id 已存在且内容不同"),
    INVALID_TRANSITION(HttpStatus.CONFLICT, "状态流转非法"),
    VERSION_CONFLICT(HttpStatus.CONFLICT, "记录已被他人修改"),
    ALREADY_CLAIMED(HttpStatus.CONFLICT, "记录已被其他处理人认领"),
    CONTENT_EMPTY(HttpStatus.UNPROCESSABLE_ENTITY, "反馈内容不能为空"),
    CONTENT_TOO_LONG(HttpStatus.UNPROCESSABLE_ENTITY, "反馈内容过长"),
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "请求过于频繁"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "服务内部异常");

    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
