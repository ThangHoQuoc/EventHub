package com.eventhub.eventhub_backend.payment.service.settlement;

import com.eventhub.eventhub_backend.booking.entity.BookingStatus;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttemptStatus;

/**
 * Kết quả xử lý một thông báo từ cổng.
 *
 * @param alreadyProcessed attempt đã có kết quả cuối từ trước (IPN gửi lặp); không thay đổi gì
 */
public record SettlementOutcome(String bookingId,
                                String txnRef,
                                PaymentAttemptStatus attemptStatus,
                                BookingStatus bookingStatus,
                                boolean alreadyProcessed) {

    public boolean refundRequired() {
        return attemptStatus == PaymentAttemptStatus.REFUND_REQUIRED;
    }
}
