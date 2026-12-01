package com.eventhub.eventhub_backend.payment.dto.response;

import lombok.*;
import lombok.experimental.FieldDefaults;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class PaymentUrlResponse {

    String paymentUrl;
    String bookingId;
    String provider;
    /** Mã giao dịch gửi sang cổng, riêng cho lần thanh toán này. */
    String txnRef;
    /** Link hết hạn đúng lúc chỗ giữ hết hạn. */
    Instant expiresAt;
}
