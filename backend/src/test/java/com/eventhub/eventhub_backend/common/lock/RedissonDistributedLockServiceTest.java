package com.eventhub.eventhub_backend.common.lock;

import com.eventhub.eventhub_backend.support.RedisTestServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Hai RedissonClient riêng = hai instance backend. Khóa phải có hiệu lực giữa chúng,
 * điều mà bản in-memory không làm được.
 */
@ExtendWith(RedisTestServer.Condition.class)
class RedissonDistributedLockServiceTest {

    private static RedissonClient clientA;
    private static RedissonClient clientB;
    private static RedissonDistributedLockService instanceA;
    private static RedissonDistributedLockService instanceB;

    @BeforeAll
    static void connect() {
        String url = RedisTestServer.get().redisUrl();
        clientA = client(url);
        clientB = client(url);
        instanceA = new RedissonDistributedLockService(clientA);
        instanceB = new RedissonDistributedLockService(clientB);
    }

    private static RedissonClient client(String url) {
        Config config = new Config();
        config.useSingleServer().setAddress(url);
        return Redisson.create(config);
    }

    @AfterAll
    static void shutdown() {
        if (clientA != null) clientA.shutdown();
        if (clientB != null) clientB.shutdown();
    }

    @Test
    void schedulerRunsOnOnlyOneInstanceWhileLockIsHeld() throws Exception {
        String key = "scheduler:test-" + UUID.randomUUID();
        CountDownLatch holding = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Thread onA = new Thread(() -> instanceA.tryExecuteWithLock(key, Duration.ofSeconds(10), () -> {
            holding.countDown();
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        onA.start();
        assertThat(holding.await(5, TimeUnit.SECONDS)).isTrue();

        AtomicBoolean ranOnB = new AtomicBoolean();
        assertThat(instanceB.tryExecuteWithLock(key, Duration.ofSeconds(10), () -> ranOnB.set(true))).isFalse();
        assertThat(ranOnB).isFalse();

        release.countDown();
        onA.join(5000);
        assertThat(instanceB.tryExecuteWithLock(key, Duration.ofSeconds(10), () -> ranOnB.set(true))).isTrue();
        assertThat(ranOnB).isTrue();
    }

    @Test
    void lockExpiresWhenHolderDiesSoNextRoundIsNotBlocked() throws Exception {
        String key = "scheduler:orphan-" + UUID.randomUUID();
        // Mô phỏng instance chết khi đang giữ khóa: lấy khóa với lease 1s và không bao giờ nhả.
        assertThat(clientA.getLock(RedissonDistributedLockService.KEY_PREFIX + key)
                .tryLock(0, 1, TimeUnit.SECONDS)).isTrue();
        assertThat(instanceB.tryExecuteWithLock(key, Duration.ofSeconds(5), () -> { })).isFalse();
        Thread.sleep(1500);
        assertThat(instanceB.tryExecuteWithLock(key, Duration.ofSeconds(5), () -> { })).isTrue();
    }

    @Test
    void executeWithLockGivesMutualExclusionAcrossInstances() throws InterruptedException {
        String key = "lock:counter-" + UUID.randomUUID();
        AtomicInteger counter = new AtomicInteger();
        int perThread = 20;
        ExecutorService pool = Executors.newFixedThreadPool(6);
        CountDownLatch done = new CountDownLatch(6);
        for (int i = 0; i < 6; i++) {
            RedissonDistributedLockService instance = i % 2 == 0 ? instanceA : instanceB;
            pool.submit(() -> {
                try {
                    for (int j = 0; j < perThread; j++) {
                        instance.executeWithLock(key, 10, 5, (Runnable) () -> {
                            int current = counter.get();
                            Thread.yield();
                            counter.set(current + 1);
                        });
                    }
                } finally {
                    done.countDown();
                }
            });
        }
        assertThat(done.await(60, TimeUnit.SECONDS)).isTrue();
        pool.shutdown();
        assertThat(counter.get()).isEqualTo(6 * perThread);
    }
}
