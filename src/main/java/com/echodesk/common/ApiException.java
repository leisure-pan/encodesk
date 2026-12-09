package com.echodesk.common;

/** 业务异常：携带错误码与定位信息，由全局异常处理器统一转换为响应。 */
public class ApiException extends RuntimeException {

    private final ErrorCode code;
    private final transient Object details;

    public ApiException(ErrorCode code, String message) {
        this(code, message, null);
    }

    public ApiException(ErrorCode code, String message, Object details) {
        super(message);
        this.code = code;
        this.details = details;
    }

    public ErrorCode code() {
        return code;
    }

    public Object getDetails() {
        return details;
    }
}
