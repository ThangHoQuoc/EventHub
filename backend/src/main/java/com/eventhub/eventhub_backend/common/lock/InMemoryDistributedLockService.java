package com.eventhub.eventhub_backend.common.lock;

import com.eventhub.eventhub_backend.common.exception.AppException;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Khóa trong JVM. Chỉ dùng khi chạy một instance (local, test) hoặc khi chưa bật Redis.
 *
 * <p>Lock của mỗi key được giữ lại trong map, không xóa sau khi nhả. Bản cũ xóa lock khi
 * không còn luồng xếp hàng, nhưng một luồng có thể đã lấy instance lock cũ mà chưa kịp
 * {@code tryLock}; luồng sau đó tạo lock mới, và hai luồng cùng vào vùng găng.
 * Số key là hữu hạn (theo tên scheduler/tài nguyên) nên giữ lại không tốn đáng kể.
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "eventhub.redis.enabled", havingValue = "false", matchIfMissing = true)
public class InMemoryDistributedLockService implements DistributedLockService {

    private final ConcurrentHashMap<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    private ReentrantLock lockFor(String key) {
        return locks.computeIfAbsent(key, k -> new ReentrantLock(true));
    }

    @Override
    public <T> T executeWithLock(String lockKey, long waitTime, long leaseTime, Callable<T> task) {
        ReentrantLock lock = lockFor(lockKey);
        boolean acquired;
        try {
            acquired = lock.tryLock(waitTime, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AppException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
        if (!acquired) {
            log.warn("Failed to acquire lock for key '{}' within {} seconds", lockKey, waitTime);
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
        try {
            return task.call();
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        } finally {
            lock.unlock();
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
        ReentrantLock lock = lockFor(lockKey);
        if (!lock.tryLock()) {
            log.debug("Lock '{}' is held; skipping", lockKey);
            return false;
        }
        try {
            task.run();
            return true;
        } finally {
            lock.unlock();
        }
    }
}
