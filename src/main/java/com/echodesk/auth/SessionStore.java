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

    /**
     * 解析并顺延有效期（滑动过期）：每次携带有效令牌的请求，都把过期时间推到 now + ttl。
     *
     * 用 compute 而不是「先 get 再 put」：同一令牌的并发请求会在同一个哈希桶上串行，
     * 最终生效的是最后一次写入。若用 get-then-put，较慢的线程可能拿着旧快照覆盖，
     * 把刚续上的过期时间又倒退回更早的时刻。
     *
     * 返回空表示令牌不存在或已过期，compute 返回 null 时会顺带删除该条目。
     */
    public Optional<Session> resolveAndRenew(String token, Duration ttl) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        Instant now = Instant.now();
        Session renewed = sessions.compute(token, (key, current) -> {
            if (current == null || current.expiresAt().isBefore(now)) {
                return null;
            }
            return new Session(current.user(), now.plus(ttl));
        });
        return Optional.ofNullable(renewed);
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
