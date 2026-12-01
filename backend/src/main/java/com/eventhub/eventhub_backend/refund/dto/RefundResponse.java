package com.eventhub.eventhub_backend.refund.dto;

import com.eventhub.eventhub_backend.refund.entity.Refund;
import com.eventhub.eventhub_backend.refund.entity.RefundReason;
import com.eventhub.eventhub_backend.refund.entity.RefundStatus;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.Instant;

@Builder
public record RefundResponse(String id, String bookingId, String eventTitle, String customerEmail,
                             BigDecimal amount, BigDecimal bookingTotal, RefundReason reason, RefundStatus status,
                             String note, String provider, String txnRef, String providerRef, Integer attempts,
                             String lastError, Instant nextAttemptAt, Instant decidedAt, Instant completedAt,
                             Instant createdAt, Instant updatedAt) {

    public static RefundResponse from(Refund r) {
        var booking = r.getBooking();
        String eventTitle = booking.getItems() == null || booking.getItems().isEmpty() ? null
                : booking.getItems().getFirst().getTicketType().getEvent().getTitle();
        return RefundResponse.builder()
                .id(r.getId())
                .bookingId(booking.getId())
                .eventTitle(eventTitle)
                .customerEmail(booking.getCustomer() == null ? null : booking.getCustomer().getEmail())
                .amount(r.getAmount())
                .bookingTotal(booking.getTotalAmount())
                .reason(r.getReason())
                .status(r.getStatus())
                .note(r.getNote())
                .provider(r.getPaymentAttempt() == null ? null : r.getPaymentAttempt().getProvider())
                .txnRef(r.getPaymentAttempt() == null ? null : r.getPaymentAttempt().getTxnRef())
                .providerRef(r.getProviderRef())
                .attempts(r.getAttempts())
                .lastError(r.getLastError())
                .nextAttemptAt(r.getNextAttemptAt())
                .decidedAt(r.getDecidedAt())
                .completedAt(r.getCompletedAt())
                .createdAt(r.getCreatedAt())
                .updatedAt(r.getUpdatedAt())
                .build();
    }
}
