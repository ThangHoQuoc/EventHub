package com.eventhub.eventhub_backend.checkin.entity;

import com.eventhub.eventhub_backend.common.entity.BaseEntity;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.user.entity.User;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.time.Instant;

/**
 * Nhân viên soát vé của MỘT sự kiện (mục 3.3). Chỉ có quyền quét vé và hoàn tác lượt quét của sự kiện đó;
 * vai trò tài khoản (CUSTOMER/ORGANIZER) giữ nguyên.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@Entity
@Table(name = "event_staff")
public class EventStaff extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "event_id", nullable = false)
    Event event;

    /** Luôn chữ thường. */
    @Column(nullable = false)
    String email;

    /** Gắn khi người được mời bấm link và đăng nhập đúng email. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    EventStaffStatus status;

    /** SHA-256 (hex) của token trong link mời; token gốc chỉ nằm trong email. */
    @Column(length = 64)
    String inviteTokenHash;

    Instant inviteExpiresAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invited_by", nullable = false)
    User invitedBy;

    Instant acceptedAt;

    Instant revokedAt;
}
