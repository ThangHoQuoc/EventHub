package com.eventhub.eventhub_backend.refund.entity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;

/**
 * Ba mẫu chính sách hoàn vé (mục 2.6). Organizer chọn cho từng sự kiện; lúc đặt vé, chính sách được
 * chụp lại vào booking nên đổi chính sách về sau không ảnh hưởng người đã mua.
 * Sự kiện bị hủy thì luôn hoàn 100%, bất kể chính sách.
 */
public enum RefundPolicy {
    /** Không hoàn khi khách đổi ý (mặc định, giống điều khoản trước đây). */
    NO_REFUND,
    /** Hoàn 100% nếu yêu cầu trước giờ bắt đầu ít nhất 24 giờ. */
    FLEXIBLE,
    /** Hoàn 100% nếu trước ít nhất 7 ngày, 50% nếu trước ít nhất 48 giờ, sau đó không hoàn. */
    STANDARD;

    public int refundPercent(Instant requestedAt, Instant eventStartAt) {
        if (eventStartAt == null || !requestedAt.isBefore(eventStartAt)) {
            return 0;
        }
        Duration before = Duration.between(requestedAt, eventStartAt);
        return switch (this) {
            case NO_REFUND -> 0;
            case FLEXIBLE -> before.compareTo(Duration.ofHours(24)) >= 0 ? 100 : 0;
            case STANDARD -> before.compareTo(Duration.ofDays(7)) >= 0 ? 100
                    : before.compareTo(Duration.ofHours(48)) >= 0 ? 50 : 0;
        };
    }

    /** Làm tròn xuống tới đồng (VND không có phần lẻ). */
    public static BigDecimal amountFor(BigDecimal total, int percent) {
        if (total == null || percent <= 0) {
            return BigDecimal.ZERO;
        }
        return total.multiply(BigDecimal.valueOf(percent)).divide(BigDecimal.valueOf(100), 0, RoundingMode.DOWN);
    }
}
