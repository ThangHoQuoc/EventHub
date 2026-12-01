package com.eventhub.eventhub_backend.notification.outbox;

import com.eventhub.eventhub_backend.common.entity.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.time.Instant;

/**
 * Một email chờ gửi (transactional outbox, mục 2.7).
 *
 * <p>Dòng này được ghi trong CÙNG transaction với thay đổi nghiệp vụ (phát vé, hủy sự kiện, hoàn tiền):
 * commit thì chắc chắn có email trong hàng đợi, rollback thì không có email nào. Job gửi đọc hàng đợi
 * và gửi lại khi lỗi, nên app chết giữa chừng cũng không mất email (gửi ít nhất một lần).
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@Entity
@Table(name = "outbox_messages")
public class OutboxMessage extends BaseEntity {

    @Column(nullable = false, length = 64)
    String kind;

    @Column(nullable = false)
    String recipient;

    @Column(nullable = false, length = 500)
    String subject;

    @Column(nullable = false, columnDefinition = "text")
    String body;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    OutboxStatus status;

    @Builder.Default
    @Column(nullable = false)
    Integer attempts = 0;

    @Column(nullable = false)
    Instant nextAttemptAt;

    @Column(columnDefinition = "text")
    String lastError;

    Instant sentAt;

    /** Khóa chống ghi trùng cho cùng một thông báo nghiệp vụ (ví dụ "event-cancelled:<bookingId>"). */
    @Column(unique = true)
    String dedupeKey;
}
