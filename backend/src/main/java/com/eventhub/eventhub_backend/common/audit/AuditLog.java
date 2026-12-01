package com.eventhub.eventhub_backend.common.audit;

import com.eventhub.eventhub_backend.common.entity.BaseEntity;
import com.eventhub.eventhub_backend.user.entity.User;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.FieldDefaults;

/** Ai làm gì, lúc nào, trên đối tượng nào. Chỉ thêm, không sửa/xóa. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@Entity
@Table(name = "audit_logs")
public class AuditLog extends BaseEntity {

    /** Rỗng khi hệ thống (job) tự thực hiện. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_id")
    User actor;

    @Column(nullable = false, length = 64)
    String action;

    @Column(nullable = false, length = 32)
    String targetType;

    @Column(nullable = false)
    String targetId;

    @Column(columnDefinition = "text")
    String details;
}
