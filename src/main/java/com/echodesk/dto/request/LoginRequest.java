package com.echodesk.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** 登录请求体：演示环境只用工号，不校验密码。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record LoginRequest(String userId) {
}
