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

    /** Mỗi khóa giữ cửa sổ của riêng nó, để lượt dọn do khóa có cửa sổ ngắn không xóa nhầm khóa có cửa sổ dài. */
    private record Bucket(Deque<Long> times, long windowMillis) {
    }

    private final ConcurrentHashMap<String, Bucket> hits = new ConcurrentHashMap<>();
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
        hits.compute(key, (k, bucket) -> {
            Deque<Long> d = bucket == null ? new ArrayDeque<>() : bucket.times();
            while (!d.isEmpty() && d.peekFirst() <= from) {
                d.pollFirst();
            }
            if (d.size() < limit) {
                d.addLast(now);
                allowed[0] = true;
            }
            return new Bucket(d, window.toMillis());
        });
        if (hits.size() > CLEANUP_THRESHOLD) {
            // Dọn từng khóa qua computeIfPresent để không đọc deque trong lúc luồng khác đang sửa nó.
            for (String k : hits.keySet()) {
                hits.computeIfPresent(k, (ignored, b) -> {
                    Long last = b.times().peekLast();
                    return last == null || last <= now - b.windowMillis() ? null : b;
                });
            }
        }
        return allowed[0];
    }
}
