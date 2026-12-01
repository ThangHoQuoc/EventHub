package com.eventhub.eventhub_backend.common.lock;

import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class InMemoryDistributedLockServiceTest {

    private final InMemoryDistributedLockService lockService = new InMemoryDistributedLockService();

    /** Bản cũ thỉnh thoảng ra 499/500 vì xóa lock khỏi map khi còn luồng vừa lấy instance cũ. */
    @RepeatedTest(5)
    void executeWithLockGivesMutualExclusion() throws InterruptedException {
        int threads = 10;
        int incrementsPerThread = 50;
        AtomicInteger counter = new AtomicInteger();
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        for (int i = 0; i < threads; i++) {
            executor.submit(() -> {
                try {
                    start.await();
                    for (int j = 0; j < incrementsPerThread; j++) {
                        lockService.executeWithLock("lock:inventory:ticket-type-1", 5, 2, (Runnable) () -> {
                            int current = counter.get();
                            Thread.yield();
                            counter.set(current + 1);
                        });
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
        executor.shutdown();
        assertThat(counter.get()).isEqualTo(threads * incrementsPerThread);
    }

    @Test
    void tryExecuteSkipsWhileAnotherThreadHoldsTheLock() throws Exception {
        CountDownLatch holding = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Thread holder = new Thread(() -> lockService.tryExecuteWithLock("scheduler:x", Duration.ofSeconds(5), () -> {
            holding.countDown();
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        holder.start();
        assertThat(holding.await(5, TimeUnit.SECONDS)).isTrue();

        AtomicBoolean ran = new AtomicBoolean();
        assertThat(lockService.tryExecuteWithLock("scheduler:x", Duration.ofSeconds(5), () -> ran.set(true))).isFalse();
        assertThat(ran).isFalse();

        release.countDown();
        holder.join(5000);
        assertThat(lockService.tryExecuteWithLock("scheduler:x", Duration.ofSeconds(5), () -> ran.set(true))).isTrue();
        assertThat(ran).isTrue();
    }
}
