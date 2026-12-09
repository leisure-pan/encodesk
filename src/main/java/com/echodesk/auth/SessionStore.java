package com.echodesk.auth;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * 会话存储。演示环境放在内存里：重启即失效，不落库、不留痕。
 * 正式接入 SSO 时替换为分布式会话（Redis）即可，接口不变。
 */
@Component
public class SessionStore {

    public record Session(CurrentUser user, Instant expiresAt) {
    }

    private final ConcurrentHashMap<String, Session> sessions = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    // 创建会话，返回会话令牌
    public String create(CurrentUser user, Duration ttl) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sessions.put(token, new Session(user, Instant.now().plus(ttl)));
        return token;
    }

    // 解析会话令牌，返回会话对象
    public Optional<Session> resolve(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        Session session = sessions.get(token);
        if (session == null) {
            return Optional.empty();
        }
        if (session.expiresAt().isBefore(Instant.now())) {
            sessions.remove(token);
            return Optional.empty();
        }
        return Optional.of(session);
    }

    // 无效会话，删除会话令牌
    public void invalidate(String token) {
        if (token != null) {
            sessions.remove(token);
        }
    }

    /** 清理过期会话，避免长期运行时内存缓慢增长。 */
    public void purgeExpired() {
        Instant now = Instant.now();
        sessions.entrySet().removeIf(entry -> entry.getValue().expiresAt().isBefore(now));
    }

    public int size() {
        return sessions.size();
    }
}
