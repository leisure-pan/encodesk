package com.echodesk.common;

import org.slf4j.MDC;

/** 请求追踪号上下文：每个请求一个 16 位十六进制 trace_id，贯穿响应与日志。 */
public final class TraceContext {

    private static final ThreadLocal<String> HOLDER = new ThreadLocal<>();

    private TraceContext() {
    }

    public static void set(String traceId) {
        HOLDER.set(traceId);
        MDC.put("trace_id", traceId);
    }

    public static String current() {
        String value = HOLDER.get();
        return value == null ? "" : value;
    }

    public static void clear() {
        HOLDER.remove();
        MDC.remove("trace_id");
    }
}
