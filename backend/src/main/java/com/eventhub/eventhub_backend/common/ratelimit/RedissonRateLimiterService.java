package com.eventhub.eventhub_backend.common.ratelimit;

import lombok.RequiredArgsConstructor;
import org.redisson.api.RRateLimiter;
import org.redisson.api.RateType;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.Duration;

/** Token bucket trên Redis: mọi instance đếm chung. Khóa tự hết hạn khi không dùng để Redis không phình. */
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "eventhub.redis.enabled", havingValue = "true")
public class RedissonRateLimiterService implements RateLimiterService {

    static final String KEY_PREFIX = "eventhub:ratelimit:";

    private final RedissonClient redissonClient;

    @Override
    public boolean tryAcquire(String key, int limit, Duration window) {
        RRateLimiter limiter = redissonClient.getRateLimiter(KEY_PREFIX + key);
        // trySetRate chỉ đặt cấu hình lần đầu; keepAlive = 2 cửa sổ rồi tự xóa.
        limiter.trySetRate(RateType.OVERALL, limit, window, window.multipliedBy(2));
        return limiter.tryAcquire();
    }
}
