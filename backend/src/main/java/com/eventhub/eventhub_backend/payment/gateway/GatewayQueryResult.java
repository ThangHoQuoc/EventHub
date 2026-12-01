package com.eventhub.eventhub_backend.payment.gateway;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Kết quả hỏi trạng thái một giao dịch.
 *
 * @param amount số tiền cổng ghi nhận (VND), có thể null khi cổng không trả
 */
public record GatewayQueryResult(Status status, BigDecimal amount, String transactionNo, String responseCode,
                                 Instant paidAt, String message, String raw) {

    public enum Status {
        /** Đã trừ tiền thành công. */
        PAID,
        /** Khách chưa trả xong; hỏi lại sau. */
        PENDING,
        /** Giao dịch thất bại/bị hủy. */
        FAILED,
        /** Cổng không có giao dịch này (khách chưa mở link). */
        NOT_FOUND,
        /** Không hỏi được (mạng, chữ ký sai, lỗi cổng); hỏi lại sau. */
        ERROR
    }

    public static GatewayQueryResult error(String message) {
        return new GatewayQueryResult(Status.ERROR, null, null, null, null, message, null);
    }
}
