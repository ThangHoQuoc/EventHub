package com.eventhub.eventhub_backend.common.ratelimit;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

/** Cửa sổ trượt trong JVM. Chỉ đúng khi chạy 1 instance; nhiều instance thì bật Redis. */
@Service
@ConditionalOnProperty(name = "eventhub.redis.enabled", havingValue = "false", matchIfMissing = true)
public class InMemoryRateLimiterService implements RateLimiterService {

    private static final int CLEANUP_THRESHOLD = 10_000;

    private final ConcurrentHashMap<String, Deque<Long>> hits = new ConcurrentHashMap<>();
    private final Clock clock;

    public InMemoryRateLimiterService() {
        this(Clock.systemUTC());
    }

    InMemoryRateLimiterService(Clock clock) {
        this.clock = clock;
    }

    @Override
    public boolean tryAcquire(String key, int limit, Duration window) {
        long now = clock.millis();
        long from = now - window.toMillis();
        boolean[] allowed = {false};
        hits.compute(key, (k, deque) -> {
            Deque<Long> d = deque == null ? new ArrayDeque<>() : deque;
            while (!d.isEmpty() && d.peekFirst() <= from) {
                d.pollFirst();
            }
            if (d.size() < limit) {
                d.addLast(now);
                allowed[0] = true;
            }
            return d;
        });
        if (hits.size() > CLEANUP_THRESHOLD) {
            // Dọn từng khóa qua computeIfPresent để không đọc deque trong lúc luồng khác đang sửa nó.
            for (String k : hits.keySet()) {
                hits.computeIfPresent(k, (ignored, d) -> {
                    Long last = d.peekLast();
                    return last == null || last <= from ? null : d;
                });
            }
        }
        return allowed[0];
    }
}
