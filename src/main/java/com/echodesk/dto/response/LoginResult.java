package com.echodesk.dto.response;

import com.echodesk.auth.CurrentUser;
import java.time.Instant;

/**
 * 登录结果：token 同时写入 HttpOnly Cookie 与响应体，脚本可直接用 Bearer。
 *
 * expiresAt 是"登录这一刻算出的首次过期时间"。会话采用滑动过期，
 * 之后每次请求都会顺延，真实失效时间以最后一次请求 + ttl 为准。
 * 该字段只用于让调用方知道"至少能用多久"，不要拿它做客户端定时登出。
 */
public record LoginResult(String token, Instant expiresAt, CurrentUser user) {
}
