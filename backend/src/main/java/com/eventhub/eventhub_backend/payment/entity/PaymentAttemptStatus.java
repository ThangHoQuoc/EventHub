package com.eventhub.eventhub_backend.payment.entity;

/**
 * Trạng thái một lần thanh toán (một TxnRef gửi sang cổng).
 *
 * <ul>
 *   <li>{@code PENDING}: đã tạo link, chưa có kết quả.</li>
 *   <li>{@code SUCCESS}: tiền về trong hạn giữ chỗ, đơn được xác nhận.</li>
 *   <li>{@code SUCCESS_LATE}: tiền về sau hạn giữ chỗ nhưng vẫn còn vé, đơn được xác nhận lại.</li>
 *   <li>{@code REFUND_REQUIRED}: tiền đã về nhưng không giao được vé; luôn kèm một bản ghi Refund.</li>
 *   <li>{@code FAILED}: cổng báo giao dịch thất bại/bị hủy.</li>
 *   <li>{@code EXPIRED}: hết hạn giữ chỗ khi chưa có kết quả. Vẫn nhận IPN thành công đến muộn.</li>
 * </ul>
 */
public enum PaymentAttemptStatus {
    PENDING,
    SUCCESS,
    SUCCESS_LATE,
    REFUND_REQUIRED,
    FAILED,
    EXPIRED;

    /** Đã có kết quả cuối từ cổng; IPN gửi lại chỉ cần trả "đã xử lý". */
    public boolean isFinal() {
        return this == SUCCESS || this == SUCCESS_LATE || this == REFUND_REQUIRED || this == FAILED;
    }
}
