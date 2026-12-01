package com.eventhub.eventhub_backend.event.cancellation;

import com.eventhub.eventhub_backend.common.entity.BaseEntity;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.user.entity.User;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.time.Instant;

/** Yêu cầu hủy sự kiện. Mỗi sự kiện có tối đa một yêu cầu chưa bị từ chối (unique index một phần). */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@Entity
@Table(name = "event_cancellations")
public class EventCancellation extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "event_id", nullable = false)
    Event event;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "requested_by", nullable = false)
    User requestedBy;

    @Column(nullable = false, columnDefinition = "text")
    String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    EventCancellationStatus status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decided_by")
    User decidedBy;

    Instant decidedAt;

    @Column(columnDefinition = "text")
    String decisionNote;

    Instant completedAt;
}
