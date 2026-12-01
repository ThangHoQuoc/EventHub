package com.eventhub.eventhub_backend.payment.service;

import com.eventhub.eventhub_backend.payment.dto.request.CreatePaymentUrlRequest;
import com.eventhub.eventhub_backend.payment.dto.response.PaymentAttemptResponse;
import com.eventhub.eventhub_backend.payment.dto.response.PaymentResultResponse;
import com.eventhub.eventhub_backend.payment.dto.response.PaymentUrlResponse;

import java.util.List;
import java.util.Map;

public interface VnpayPaymentService {

    /** Tạo một PaymentAttempt mới (TxnRef riêng) và link VNPay hết hạn đúng lúc chỗ giữ hết hạn. */
    PaymentUrlResponse createPaymentUrl(CreatePaymentUrlRequest request, String ipAddress);

    /** Return URL (trình duyệt quay về). Xử lý giống IPN, idempotent, rồi trả trạng thái cho trang kết quả. */
    PaymentResultResponse handleReturn(Map<String, String> queryParams);

    /** IPN server-to-server. Không bao giờ ném exception: luôn trả {RspCode, Message} theo chuẩn VNPay. */
    Map<String, String> handleIpn(Map<String, String> queryParams);

    /** Mọi lần thanh toán của một booking (admin/CSKH). */
    List<PaymentAttemptResponse> getAttempts(String bookingId);
}
