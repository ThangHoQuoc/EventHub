package com.eventhub.eventhub_backend.event.entity;

import com.eventhub.eventhub_backend.common.entity.BaseEntity;
import com.eventhub.eventhub_backend.refund.entity.RefundPolicy;
import com.eventhub.eventhub_backend.ticket.entity.TicketType;
import com.eventhub.eventhub_backend.user.entity.User;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.time.Instant;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@Entity
@Table(name = "events")
public class Event extends BaseEntity {

    /**
     * Khóa lạc quan: lưu một bản đã cũ thì báo lỗi thay vì ghi đè. Không có nó, một lượt sửa đang dở có thể
     * đưa sự kiện vừa hủy trở lại PUBLISHED, vì Hibernate ghi lại mọi cột kể cả status.
     */
    @Version
    @Column(nullable = false)
    Long version;

    @Column(nullable = false)
    String title;

    @Column(columnDefinition = "TEXT")
    String description;

    String thumbnailUrl;

    String category;

    @Column(nullable = false)
    String location;

    @Column(nullable = false)
    Instant startAt;

    @Column(nullable = false)
    Instant endAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    EventStatus status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "organizer_id", nullable = false)
    User organizer;

    /** Tối đa số vé một khách được giữ/mua cho sự kiện này (đơn chờ thanh toán + đã xác nhận). */
    @Builder.Default
    @Column(name = "max_tickets_per_customer", nullable = false)
    Integer maxTicketsPerCustomer = DEFAULT_MAX_TICKETS_PER_CUSTOMER;

    /** Mẫu chính sách hoàn vé (mục 2.6); được chụp vào booking lúc đặt. */
    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "refund_policy", nullable = false, length = 32)
    RefundPolicy refundPolicy = RefundPolicy.NO_REFUND;

    public static final int DEFAULT_MAX_TICKETS_PER_CUSTOMER = 10;

    @OneToMany(mappedBy = "event")
    private List<TicketType> ticketTypes;
}
