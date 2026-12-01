package com.eventhub.eventhub_backend.refund.entity;

import com.eventhub.eventhub_backend.booking.entity.Booking;
import com.eventhub.eventhub_backend.common.entity.BaseEntity;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttempt;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.FieldDefaults;

import com.eventhub.eventhub_backend.user.entity.User;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Yêu cầu hoàn tiền. Mỗi PaymentAttempt có tối đa một Refund còn hiệu lực (unique index bỏ qua REJECTED).
 * Trạng thái chỉ đổi qua {@link #transitionTo}, theo {@link RefundStatus#canTransitionTo}.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@Entity
@Table(name = "refunds")
public class Refund extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id", nullable = false)
    Booking booking;

    /** Lần thanh toán sẽ được hoàn qua cổng; rỗng với đơn xác nhận tay (hoàn bằng chuyển khoản). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payment_attempt_id")
    PaymentAttempt paymentAttempt;

    @Column(nullable = false, precision = 38, scale = 2)
    BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    RefundReason reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    RefundStatus status;

    @Column(columnDefinition = "text")
    String note;

    /** Mã giao dịch hoàn của cổng, hoặc mã chuyển khoản khi hoàn tay. */
    String providerRef;

    @Builder.Default
    @Column(nullable = false)
    Integer attempts = 0;

    @Column(columnDefinition = "text")
    String lastError;

    Instant nextAttemptAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requested_by")
    User requestedBy;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decided_by")
    User decidedBy;

    Instant decidedAt;

    Instant completedAt;

    public void transitionTo(RefundStatus target) {
        if (status == null || !status.canTransitionTo(target)) {
            throw new IllegalStateException("Refund " + getId() + ": " + status + " -> " + target + " is not allowed");
        }
        status = target;
    }
}
