package com.eventhub.eventhub_backend.refund.entity;

public enum RefundReason {
    /** Tiền về sau hạn giữ chỗ và vé đã bán hết. */
    NO_INVENTORY,
    /** Sự kiện đã hủy/hoàn tất/không còn bán khi tiền về. */
    EVENT_UNAVAILABLE,
    /** Đơn đã được thanh toán bởi một attempt khác (khách trả 2 lần). */
    DUPLICATE_PAYMENT,
    /** Khách tự yêu cầu hoàn vé theo chính sách của sự kiện; admin duyệt. */
    CUSTOMER_REQUEST,
    /** Sự kiện bị hủy sau khi đã bán vé: hoàn 100%. */
    EVENT_CANCELLED;

    /** Hoàn tiền bắt buộc do hệ thống tạo: tự duyệt, không thể từ chối. */
    public boolean isMandatory() {
        return this != CUSTOMER_REQUEST;
    }
}
