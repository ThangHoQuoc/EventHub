package com.eventhub.eventhub_backend.payment.reconciliation;

import com.eventhub.eventhub_backend.booking.entity.BookingStatus;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttemptStatus;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Báo cáo đối soát cho admin: số liệu tổng và những dòng lệch cần người xem. */
@Builder
public record ReconciliationReport(
        Instant generatedAt,
        Map<String, Long> attemptsByStatus,
        Map<String, Long> refundsByStatus,
        Map<String, Long> outboxByStatus,
        /** Đã hết lượt hỏi cổng mà vẫn chưa có kết quả. */
        List<AttemptRow> unresolvedAttempts,
        /** Đối soát ghi chú lệch (sai tiền, nghi gian lận, lỗi cổng). */
        List<AttemptRow> flaggedAttempts,
        /** Tiền đã về nhưng đơn không ở trạng thái đã xác nhận/đã hoàn. */
        List<AttemptRow> paidWithUnexpectedBooking,
        /** Đơn đã xác nhận nhưng không có Payment thành công. */
        List<BookingRow> confirmedWithoutPayment) {

    @Builder
    public record AttemptRow(String attemptId, String bookingId, String txnRef, String provider, BigDecimal amount,
                             PaymentAttemptStatus status, BookingStatus bookingStatus, Integer checkCount,
                             Instant lastCheckedAt, String note, Instant createdAt) {
    }

    @Builder
    public record BookingRow(String bookingId, BigDecimal totalAmount, BookingStatus status, Instant createdAt) {
    }
}
