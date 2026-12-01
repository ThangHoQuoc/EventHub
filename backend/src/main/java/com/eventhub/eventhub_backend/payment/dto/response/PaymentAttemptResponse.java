package com.eventhub.eventhub_backend.payment.dto.response;

import com.eventhub.eventhub_backend.payment.entity.PaymentAttemptStatus;
import com.eventhub.eventhub_backend.refund.entity.RefundReason;
import com.eventhub.eventhub_backend.refund.entity.RefundStatus;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;
import java.time.Instant;

/** Một lần thanh toán của booking, cho admin/CSKH tra cứu. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class PaymentAttemptResponse {
    String id;
    String bookingId;
    String provider;
    String txnRef;
    BigDecimal amount;
    PaymentAttemptStatus status;
    Instant expiresAt;
    String providerTransactionId;
    String providerResponseCode;
    Instant completedAt;
    Instant createdAt;
    RefundInfo refund;

    @Getter
    @Setter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @FieldDefaults(level = AccessLevel.PRIVATE)
    public static class RefundInfo {
        String id;
        BigDecimal amount;
        RefundReason reason;
        RefundStatus status;
        Instant createdAt;
    }
}
