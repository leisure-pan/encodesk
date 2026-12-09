package com.echodesk.auth;

import com.echodesk.common.ApiException;
import com.echodesk.common.ErrorCode;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 身份解析拦截器。
 * 只认令牌（Authorization 头或 HttpOnly Cookie），请求体里的任何身份字段都不参与判断。
 *
 * 会话采用滑动过期：任何一次通过校验的请求都会把过期时间顺延 ttl，
 * 因此"活跃用户不会在操作中途被踢下线"，只有连续 ttl 不活动才失效。
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    public static final String TOKEN_ATTRIBUTE = "echodesk.token";
    private static final String COOKIE_NAME = "sid";

    private final SessionStore sessions;
    private final Duration ttl;

    public AuthInterceptor(SessionStore sessions,
                           @Value("${echodesk.session-ttl-hours:12}") long ttlHours) {
        this.sessions = sessions;
        this.ttl = Duration.ofHours(ttlHours);
    }

    @Override
    public boolean preHandle(jakarta.servlet.http.HttpServletRequest request,
                             jakarta.servlet.http.HttpServletResponse response,
                             Object handler) {
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }
        // 从请求头或 Cookie 中解析会话令牌
        String token = resolveToken(request);
        if (token == null) {
            throw new ApiException(ErrorCode.UNAUTHENTICATED, "请先登录");
        }
        // 解析的同时续期：过期判断与顺延在同一次原子操作里完成
        SessionStore.Session session = sessions.resolveAndRenew(token, ttl)
                .orElseThrow(() -> new ApiException(ErrorCode.TOKEN_EXPIRED, "登录状态已过期，请重新登录"));
        CurrentUserHolder.set(session.user());
        request.setAttribute(TOKEN_ATTRIBUTE, token);

        // 服务端续期后必须把 Cookie 的 maxAge 一起顺延：浏览器按 maxAge 自行删除 Cookie，
        // 若只续服务端，Cookie 到点仍会消失，用户看到的就是"明明还在用却被登出"。
        // 只在用 Cookie 认证时下发，Bearer 调用不需要多余的 Set-Cookie。
        if (isCookieAuth(request)) {
            response.addHeader(HttpHeaders.SET_COOKIE, sessionCookie(token).toString());
        }
        return true;
    }

    @Override
    public void afterCompletion(jakarta.servlet.http.HttpServletRequest request,
                                jakarta.servlet.http.HttpServletResponse response,
                                Object handler, Exception ex) {
        CurrentUserHolder.clear();
    }

    /** 与登录时下发的 Cookie 保持完全一致的属性，避免同名 Cookie 出现两份不同作用域。 */
    private ResponseCookie sessionCookie(String token) {
        return ResponseCookie.from(COOKIE_NAME, token)
                .httpOnly(true)
                .path("/")
                .sameSite("Lax")
                .maxAge(ttl)
                .build();
    }

    /** 头部优先于 Cookie：同时携带时以 Authorization 为准，此时不必回写 Cookie。 */
    private static boolean isCookieAuth(jakarta.servlet.http.HttpServletRequest request) {
        return bearerToken(request) == null && cookieToken(request) != null;
    }

    public static String resolveToken(jakarta.servlet.http.HttpServletRequest request) {
        String bearer = bearerToken(request);
        return bearer != null ? bearer : cookieToken(request);
    }

    private static String bearerToken(jakarta.servlet.http.HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String value = header.substring(7).trim();
            if (!value.isEmpty()) {
                return value;
            }
        }
        return null;
    }

    private static String cookieToken(jakarta.servlet.http.HttpServletRequest request) {
        if (request.getCookies() != null) {
            for (jakarta.servlet.http.Cookie cookie : request.getCookies()) {
                if (COOKIE_NAME.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                    return cookie.getValue();
                }
            }
        }
        return null;
    }
}
