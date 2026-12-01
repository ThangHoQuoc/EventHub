package com.eventhub.eventhub_backend.common.lock;

import java.time.Duration;
import java.util.concurrent.Callable;

/**
 * Khóa loại trừ theo key.
 *
 * <p>Hai bản cài đặt, chọn bằng {@code eventhub.redis.enabled}:
 * <ul>
 *   <li>{@link RedissonDistributedLockService}: khóa trên Redis, có hiệu lực giữa nhiều instance backend.</li>
 *   <li>{@link InMemoryDistributedLockService}: khóa trong JVM, chỉ đúng khi chạy 1 instance (local, test).</li>
 * </ul>
 *
 * <p>Đây không phải lớp chống bán vượt. Nguồn sự thật chống oversell là khóa hàng PostgreSQL
 * ({@code PESSIMISTIC_WRITE}) và ràng buộc CHECK trong DB. Khóa này dùng để tránh chạy trùng
 * scheduler khi có nhiều instance.
 */
public interface DistributedLockService {

    /**
     * Chờ tối đa {@code waitTime} giây để lấy khóa rồi chạy task. Không lấy được thì ném AppException.
     *
     * @param leaseTime số giây khóa tự hết hạn nếu instance giữ khóa chết giữa chừng (bản in-memory bỏ qua)
     */
    <T> T executeWithLock(String lockKey, long waitTime, long leaseTime, Callable<T> task);

    void executeWithLock(String lockKey, long waitTime, long leaseTime, Runnable task);

    /**
     * Thử lấy khóa ngay, không chờ. Lấy được thì chạy task và trả về true; khóa đang bị giữ thì bỏ qua, trả về false.
     * Dùng cho scheduler: mỗi lượt chỉ một instance chạy.
     */
    boolean tryExecuteWithLock(String lockKey, Duration leaseTime, Runnable task);
}
