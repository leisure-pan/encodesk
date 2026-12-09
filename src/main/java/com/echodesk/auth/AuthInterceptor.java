package com.echodesk.auth;

import com.echodesk.common.ApiException;
import com.echodesk.common.ErrorCode;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 身份解析拦截器。
 * 只认令牌（Authorization 头或 HttpOnly Cookie），请求体里的任何身份字段都不参与判断。
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    public static final String TOKEN_ATTRIBUTE = "echodesk.token";

    private final SessionStore sessions;

    public AuthInterceptor(SessionStore sessions) {
        this.sessions = sessions;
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
        SessionStore.Session session = sessions.resolve(token)
                .orElseThrow(() -> new ApiException(ErrorCode.TOKEN_EXPIRED, "登录状态已过期，请重新登录"));
        CurrentUserHolder.set(session.user());
        request.setAttribute(TOKEN_ATTRIBUTE, token);
        return true;
    }

    @Override
    public void afterCompletion(jakarta.servlet.http.HttpServletRequest request,
                                jakarta.servlet.http.HttpServletResponse response,
                                Object handler, Exception ex) {
        CurrentUserHolder.clear();
    }

    
    public static String resolveToken(jakarta.servlet.http.HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String value = header.substring(7).trim();
            if (!value.isEmpty()) {
                return value;
            }
        }
        if (request.getCookies() != null) {
            for (jakarta.servlet.http.Cookie cookie : request.getCookies()) {
                if ("sid".equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                    return cookie.getValue();
                }
            }
        }
        return null;
    }
}
