package com.echodesk.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 提交反馈的请求体。
 *
 * 末尾三个字段是"陷阱字段"：接口文档规定请求体禁止携带身份信息，
 * 客户端一旦传入 user_id / role / submitter_id，直接 400，
 * 而不是悄悄忽略——静默忽略会让越权尝试不留痕迹。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SubmitRequest(
        String requestId,
        String content,
        String source,
        String clientCreatedAt,
        Object userId,
        Object role,
        Object submitterId) {
}
