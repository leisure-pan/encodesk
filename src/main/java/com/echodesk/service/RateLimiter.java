package com.echodesk.service;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 提交限流：每人每分钟 N 次，固定窗口。
 * 目的不是防攻击，而是防止误操作与脚本循环把库写满；因此用内存计数足够，
 * 多实例部署时再换成 Redis 计数即可。
 */
@Component
public class RateLimiter {

    private final int limitPerMinute;
    private final Map<String, Deque<Long>> windows = new ConcurrentHashMap<>();

    public RateLimiter(@Value("${echodesk.rate-limit.submit-per-minute:10}") int limitPerMinute) {
        this.limitPerMinute = Math.max(1, limitPerMinute);
    }
    // key是用户id
    public boolean tryAcquire(String key) {
       
        long now = System.currentTimeMillis();

        long windowStart = now - 60_000L;
        // 从窗口中移除过期的时间戳
        Deque<Long> timestamps = windows.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst() < windowStart) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= limitPerMinute) {
                return false;
            }
            timestamps.addLast(now);
        }
        // 清理过期的窗口
        if (windows.size() > 5_000) {
            windows.entrySet().removeIf(entry -> {
                Deque<Long> queue = entry.getValue();
                synchronized (queue) {
                    return queue.isEmpty();
                }
            });
        }
        return true;
    }

    public int limitPerMinute() {
        return limitPerMinute;
    }
}
