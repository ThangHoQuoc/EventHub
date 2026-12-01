package com.eventhub.eventhub_backend.booking.entity;

public enum BookingStatus {
    PENDING_PAYMENT,
    CONFIRMED,
    CANCELLED,
    EXPIRED,
    /** Khách đã hoàn vé (yêu cầu được duyệt); vé CANCELLED, chỗ đã trả lại kho. */
    REFUNDED
}
