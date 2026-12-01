package com.eventhub.eventhub_backend.payment.gateway;

/** Kết quả gửi yêu cầu hoàn tiền tới cổng. */
public record GatewayRefundResult(Status status, String providerRef, String responseCode, String message) {

    public enum Status {
        /** Cổng đã nhận và thực hiện yêu cầu hoàn. */
        SUCCEEDED,
        /** Cổng từ chối hẳn (ví dụ giao dịch không hợp lệ); thử lại không giúp gì. */
        REJECTED,
        /** Lỗi tạm thời (mạng, cổng bận); thử lại sau. */
        ERROR
    }

    public static GatewayRefundResult error(String message) {
        return new GatewayRefundResult(Status.ERROR, null, null, message);
    }
}
