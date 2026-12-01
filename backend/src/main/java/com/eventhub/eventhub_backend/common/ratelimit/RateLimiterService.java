package com.eventhub.eventhub_backend.common.ratelimit;

import java.time.Duration;

/**
 * Giới hạn tần suất theo khóa (ví dụ theo khách hàng).
 *
 * <p>Hai bản cài đặt, chọn bằng {@code eventhub.redis.enabled}: Redisson (dùng chung giữa các instance)
 * và trong JVM (chỉ đúng với 1 instance), giống {@code DistributedLockService}.
 */
public interface RateLimiterService {

    /** Lấy 1 lượt trong cửa sổ {@code window}, tối đa {@code limit} lượt. Trả false nếu đã hết lượt. */
    boolean tryAcquire(String key, int limit, Duration window);
}
