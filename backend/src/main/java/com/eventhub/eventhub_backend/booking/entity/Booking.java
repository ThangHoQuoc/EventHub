package com.eventhub.eventhub_backend.booking.entity;

import com.eventhub.eventhub_backend.common.entity.BaseEntity;
import com.eventhub.eventhub_backend.refund.entity.RefundPolicy;
import com.eventhub.eventhub_backend.payment.entity.Payment;
import com.eventhub.eventhub_backend.ticketing.entity.Ticket;
import com.eventhub.eventhub_backend.user.entity.User;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@Entity
@Table(name = "bookings")
public class Booking extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id", nullable = false)
    User customer;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    BookingStatus status;

    @Column(nullable = false)
    BigDecimal totalAmount;

    /**
     * Mốc hết hạn giữ chỗ duy nhất: scheduler hết hạn đơn và vnp_ExpireDate của link thanh toán
     * đều dùng giá trị này, nên link không thể sống lâu hơn chỗ được giữ.
     */
    @Column(name = "hold_expires_at", nullable = false)
    Instant holdExpiresAt;

    /** Chính sách hoàn vé của sự kiện tại lúc đặt (chụp lại, không đổi theo sự kiện về sau). */
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "refund_policy", nullable = false, length = 32)
    RefundPolicy refundPolicy = RefundPolicy.NO_REFUND;

    @OneToMany(mappedBy = "booking", cascade = CascadeType.ALL, orphanRemoval = true)
    List<BookingItem> items;

    @OneToMany(mappedBy = "booking", cascade = CascadeType.ALL, orphanRemoval = true)
    List<Payment> payments;

    @OneToMany(mappedBy = "booking", cascade = CascadeType.ALL, orphanRemoval = true)
    List<Ticket> tickets;
}
