package com.eventhub.eventhub_backend.payment.listener;

import com.eventhub.eventhub_backend.booking.event.BookingHoldEndedEvent;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttemptStatus;
import com.eventhub.eventhub_backend.payment.repository.PaymentAttemptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Chạy đồng bộ trong cùng transaction với việc hết hạn/hủy đơn: hai việc cùng commit hoặc cùng rollback.
 * Attempt EXPIRED vẫn nhận IPN thành công đến muộn (xem VnpayPaymentServiceImpl).
 */
@Component
@RequiredArgsConstructor
public class PaymentAttemptExpiryListener {

    private final PaymentAttemptRepository attemptRepository;

    @EventListener
    public void onHoldEnded(BookingHoldEndedEvent event) {
        if (event.bookingIds() == null || event.bookingIds().isEmpty()) {
            return;
        }
        attemptRepository.markPendingAttempts(event.bookingIds(), PaymentAttemptStatus.PENDING, PaymentAttemptStatus.EXPIRED);
    }
}
