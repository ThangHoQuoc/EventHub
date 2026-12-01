package com.eventhub.eventhub_backend.common.lock;

import com.eventhub.eventhub_backend.common.exception.AppException;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;

/**
 * Khóa phân tán trên Redis (Redisson). Có hiệu lực giữa nhiều instance backend.
 *
 * <p>Luôn đặt leaseTime để khóa tự hết hạn nếu instance giữ khóa chết. Với scheduler,
 * lease nên ngắn hơn chu kỳ chạy để lượt sau không bị chặn bởi khóa "mồ côi".
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "eventhub.redis.enabled", havingValue = "true")
public class RedissonDistributedLockService implements DistributedLockService {

    static final String KEY_PREFIX = "eventhub:lock:";

    private final RedissonClient redissonClient;

    @Override
    public <T> T executeWithLock(String lockKey, long waitTime, long leaseTime, Callable<T> task) {
        RLock lock = redissonClient.getLock(KEY_PREFIX + lockKey);
        boolean acquired;
        try {
            acquired = lock.tryLock(waitTime, leaseTime, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
        if (!acquired) {
            log.warn("Failed to acquire Redis lock '{}' within {} seconds", lockKey, waitTime);
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
        try {
            return task.call();
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        } finally {
            unlockQuietly(lock, lockKey);
        }
    }

    @Override
    public void executeWithLock(String lockKey, long waitTime, long leaseTime, Runnable task) {
        executeWithLock(lockKey, waitTime, leaseTime, () -> {
            task.run();
            return null;
        });
    }

    @Override
    public boolean tryExecuteWithLock(String lockKey, Duration leaseTime, Runnable task) {
        RLock lock = redissonClient.getLock(KEY_PREFIX + lockKey);
        boolean acquired;
        try {
            acquired = lock.tryLock(0, leaseTime.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        if (!acquired) {
            log.debug("Redis lock '{}' is held by another instance; skipping", lockKey);
            return false;
        }
        try {
            task.run();
            return true;
        } finally {
            unlockQuietly(lock, lockKey);
        }
    }

    private void unlockQuietly(RLock lock, String lockKey) {
        // Task chạy lâu hơn leaseTime thì khóa đã tự hết hạn; unlock lúc đó sẽ ném lỗi.
        if (lock.isHeldByCurrentThread()) {
            lock.unlock();
        } else {
            log.warn("Redis lock '{}' expired before the task finished; consider a longer lease", lockKey);
        }
    }
}
