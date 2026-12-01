package com.eventhub.eventhub_backend.booking.event;

import java.util.List;

/**
 * Phát trong transaction khi các đơn PENDING_PAYMENT hết hạn hoặc bị khách hủy, tức là chỗ giữ đã được trả.
 * Module payment nghe sự kiện này để đánh dấu các link thanh toán còn treo là EXPIRED.
 */
public record BookingHoldEndedEvent(List<String> bookingIds) {
}
