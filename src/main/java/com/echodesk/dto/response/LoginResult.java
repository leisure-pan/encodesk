package com.echodesk.dto.response;

import com.echodesk.auth.CurrentUser;
import java.time.Instant;

/** 登录结果：token 同时写入 HttpOnly Cookie 与响应体，脚本可直接用 Bearer。 */
public record LoginResult(String token, Instant expiresAt, CurrentUser user) {
}
