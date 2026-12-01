package com.eventhub.eventhub_backend.refund.entity;

import java.util.EnumSet;
import java.util.Set;

/**
 * Vòng đời hoàn tiền (mục 2.6). Chỉ được đi theo các mũi tên dưới đây, không nhảy cóc:
 *
 * <pre>
 * REQUESTED ─► APPROVED ─► PROCESSING ─► SUCCEEDED
 *     │            │            │
 *     ▼            │            ▼
 * REJECTED         └──────►  (tay) SUCCEEDED      FAILED ─► APPROVED (thử lại) / PROCESSING / SUCCEEDED (tay)
 * </pre>
 */
public enum RefundStatus {
    REQUESTED,
    APPROVED,
    REJECTED,
    PROCESSING,
    SUCCEEDED,
    FAILED;

    public Set<RefundStatus> next() {
        return switch (this) {
            case REQUESTED -> EnumSet.of(APPROVED, REJECTED);
            // APPROVED -> SUCCEEDED: hoàn tay (chuyển khoản) cho đơn không thanh toán qua VNPay.
            case APPROVED -> EnumSet.of(PROCESSING, SUCCEEDED);
            case PROCESSING -> EnumSet.of(SUCCEEDED, FAILED);
            case FAILED -> EnumSet.of(APPROVED, PROCESSING, SUCCEEDED);
            case REJECTED, SUCCEEDED -> EnumSet.noneOf(RefundStatus.class);
        };
    }

    public boolean canTransitionTo(RefundStatus target) {
        return next().contains(target);
    }

    public boolean isTerminal() {
        return next().isEmpty();
    }
}
