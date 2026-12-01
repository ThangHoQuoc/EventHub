package com.eventhub.eventhub_backend.refund.entity;

import com.eventhub.eventhub_backend.booking.entity.Booking;
import com.eventhub.eventhub_backend.common.entity.BaseEntity;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttempt;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;

/** Yêu cầu hoàn tiền. Mỗi PaymentAttempt có tối đa một Refund (ràng buộc unique trong DB). */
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

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payment_attempt_id", nullable = false, unique = true)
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
}
