package com.eventhub.eventhub_backend.checkin.entity;

import com.eventhub.eventhub_backend.common.entity.BaseEntity;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.ticketing.entity.Ticket;
import com.eventhub.eventhub_backend.user.entity.User;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.FieldDefaults;

/** Một lượt quét hoặc một lần hoàn tác tại cổng: ai, lúc nào, vé nào, kết quả gì. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@Entity
@Table(name = "check_in_logs")
public class CheckInLog extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "event_id", nullable = false)
    Event event;

    /** Rỗng khi không tìm ra vé (NOT_FOUND, INVALID_QR, TOO_EARLY...). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ticket_id")
    Ticket ticket;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_id", nullable = false)
    User actor;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    CheckInAction action;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    CheckInResult result;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    CheckInInputMethod inputMethod;

    @Column(length = 500)
    String note;
}
