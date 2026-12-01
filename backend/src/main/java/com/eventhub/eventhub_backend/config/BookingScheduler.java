package com.eventhub.eventhub_backend.config;

import com.eventhub.eventhub_backend.booking.service.BookingService;
import com.eventhub.eventhub_backend.common.lock.DistributedLockService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

@Component
@RequiredArgsConstructor
public class BookingScheduler {

    private static final long PAYMENT_TIMEOUT_SECONDS = 900;

    private final BookingService bookingService;
    private final DistributedLockService lockService;

    @Scheduled(fixedRate = 60000)
    public void expirePendingBookings() {
        // Nhiều instance: mỗi lượt chỉ một instance chạy. Lease < chu kỳ 60s để khóa mồ côi không chặn lượt sau.
        lockService.tryExecuteWithLock("scheduler:booking-expiry", Duration.ofSeconds(50), () ->
                bookingService.expirePendingBookings(Instant.now().minusSeconds(PAYMENT_TIMEOUT_SECONDS)));
    }
}
