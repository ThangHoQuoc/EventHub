package com.eventhub.eventhub_backend.payment.entity;

import com.eventhub.eventhub_backend.booking.entity.Booking;
import com.eventhub.eventhub_backend.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;
import java.time.Instant;

/** Một lần khách bấm thanh toán. Mỗi attempt có TxnRef riêng, nên tra được mọi lần thử theo booking. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@Entity
@Table(name = "payment_attempts")
public class PaymentAttempt extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id", nullable = false)
    Booking booking;

    @Column(nullable = false, length = 32)
    String provider;

    @Column(name = "txn_ref", nullable = false, unique = true, length = 64)
    String txnRef;

    @Column(nullable = false, precision = 38, scale = 2)
    BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    PaymentAttemptStatus status;

    /** Bằng booking.holdExpiresAt tại thời điểm tạo link; cũng là vnp_ExpireDate. */
    @Column(name = "expires_at", nullable = false)
    Instant expiresAt;

    @Column(name = "provider_transaction_id")
    String providerTransactionId;

    @Column(name = "provider_response_code", length = 16)
    String providerResponseCode;

    /** Toàn bộ tham số cổng gửi về (đã bỏ chữ ký), để CSKH/đối soát tra cứu. */
    @Column(name = "raw_response", columnDefinition = "text")
    String rawResponse;

    @Column(name = "completed_at")
    Instant completedAt;

    /** Lần gần nhất job đối soát hỏi cổng (querydr) về attempt này. */
    @Column(name = "last_checked_at")
    Instant lastCheckedAt;

    @Builder.Default
    @Column(name = "check_count", nullable = false)
    Integer checkCount = 0;

    /** Điểm lệch phát hiện khi đối soát (sai số tiền, trạng thái lạ); hiện trên màn admin. */
    @Column(name = "reconcile_note", columnDefinition = "text")
    String reconcileNote;
}
