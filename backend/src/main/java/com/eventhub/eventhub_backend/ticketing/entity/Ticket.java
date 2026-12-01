package com.eventhub.eventhub_backend.ticketing.entity;

import com.eventhub.eventhub_backend.booking.entity.Booking;
import com.eventhub.eventhub_backend.common.entity.BaseEntity;
import com.eventhub.eventhub_backend.ticket.entity.TicketType;
import com.eventhub.eventhub_backend.user.entity.User;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@Entity
@Table(name = "issued_tickets")
public class Ticket extends BaseEntity {

    /** 26 ký tự Crockford base32, ngẫu nhiên 128 bit. Xem {@code TicketCodes}. */
    @Column(nullable = false, unique = true)
    String ticketCode;

    /** 10 ký tự đầu của ticketCode, để gõ tay tại cổng (luôn tra kèm eventId). */
    @Column(nullable = false, length = 16)
    String shortCode;

    /** Tăng khi cấp lại QR; QR mang version cũ bị từ chối. */
    @Builder.Default
    @Column(nullable = false)
    Integer qrVersion = 1;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    TicketStatus status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id", nullable = false)
    Booking booking;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ticket_type_id", nullable = false)
    TicketType ticketType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id", nullable = false)
    User customer;

    Instant checkedInAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "checked_in_by")
    User checkedInBy;
}
