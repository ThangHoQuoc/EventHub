package com.eventhub.eventhub_backend.payment.gateway;

import com.eventhub.eventhub_backend.payment.entity.PaymentAttempt;

import java.math.BigDecimal;

/**
 * Các thao tác chủ động với cổng thanh toán (ngoài luồng IPN/return URL): hỏi trạng thái giao dịch và hoàn tiền.
 * Không ném exception khi cổng lỗi; trả về kết quả ERROR để job thử lại.
 */
public interface PaymentGateway {

    /** Mã provider, khớp với {@link PaymentAttempt#getProvider()}. */
    String provider();

    GatewayQueryResult query(PaymentAttempt attempt);

    /**
     * Yêu cầu cổng hoàn tiền cho một giao dịch đã thành công.
     *
     * @param requestId mã yêu cầu duy nhất, dùng lại khi thử lại để cổng nhận ra trùng
     */
    GatewayRefundResult refund(PaymentAttempt attempt, BigDecimal amount, String requestId, String createdBy);
}
