package com.eventhub.eventhub_backend.refund.entity;

public enum RefundReason {
    /** Tiền về sau hạn giữ chỗ và vé đã bán hết. */
    NO_INVENTORY,
    /** Sự kiện đã hủy/hoàn tất/không còn bán khi tiền về. */
    EVENT_UNAVAILABLE,
    /** Đơn đã được thanh toán bởi một attempt khác (khách trả 2 lần). */
    DUPLICATE_PAYMENT
}
