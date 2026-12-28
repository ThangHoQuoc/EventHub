package com.eventhub.eventhub_backend.common.ratelimit;

import com.eventhub.eventhub_backend.support.RedisTestServer;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimiterServiceTest {

    @Test
    void inMemoryLimiterAllowsLimitPerWindowThenRecovers() {
        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-01T10:00:00Z"));
        Clock clock = new Clock() {
            @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public Instant instant() { return now.get(); }
        };
        InMemoryRateLimiterService limiter = new InMemoryRateLimiterService(clock);

        for (int i = 0; i < 3; i++) {
            assertThat(limiter.tryAcquire("customer-a", 3, Duration.ofMinutes(1))).isTrue();
        }
        assertThat(limiter.tryAcquire("customer-a", 3, Duration.ofMinutes(1))).isFalse();
        assertThat(limiter.tryAcquire("customer-b", 3, Duration.ofMinutes(1))).as("khóa khác không bị ảnh hưởng").isTrue();

        now.set(now.get().plusSeconds(61));
        assertThat(limiter.tryAcquire("customer-a", 3, Duration.ofMinutes(1))).isTrue();
    }

    @Test
    void cleanupTriggeredByShortWindowKeepsLongWindowCounts() {
        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-01T10:00:00Z"));
        Clock clock = new Clock() {
            @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public Instant instant() { return now.get(); }
        };
        InMemoryRateLimiterService limiter = new InMemoryRateLimiterService(clock);
        assertThat(limiter.tryAcquire("daily", 1, Duration.ofDays(1))).isTrue();

        now.set(now.get().plusSeconds(120));
        for (int i = 0; i <= 10_000; i++) {
            limiter.tryAcquire("short-" + i, 1, Duration.ofMinutes(1));
        }
        assertThat(limiter.tryAcquire("daily", 1, Duration.ofDays(1))).isFalse();
    }

    /** Hai RedissonClient = hai instance backend: phải dùng chung một hạn mức. */
    @Nested
    @ExtendWith(RedisTestServer.Condition.class)
    class Redis {
        @Test
        void limitIsSharedAcrossInstances() {
            String url = RedisTestServer.get().redisUrl();
            RedissonClient a = client(url);
            RedissonClient b = client(url);
            try {
                RedissonRateLimiterService instanceA = new RedissonRateLimiterService(a);
                RedissonRateLimiterService instanceB = new RedissonRateLimiterService(b);
                String key = "test-" + UUID.randomUUID();
                int allowed = 0;
                for (int i = 0; i < 6; i++) {
                    RedissonRateLimiterService target = i % 2 == 0 ? instanceA : instanceB;
                    if (target.tryAcquire(key, 4, Duration.ofMinutes(1))) allowed++;
                }
                assertThat(allowed).isEqualTo(4);
            } finally {
                a.shutdown();
                b.shutdown();
            }
        }

        private RedissonClient client(String url) {
            Config config = new Config();
            config.useSingleServer().setAddress(url);
            return Redisson.create(config);
        }
    }
}
