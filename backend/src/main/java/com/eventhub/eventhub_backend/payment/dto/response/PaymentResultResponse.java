package com.eventhub.eventhub_backend.payment.dto.response;

import com.eventhub.eventhub_backend.booking.entity.BookingStatus;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttemptStatus;
import lombok.*;
import lombok.experimental.FieldDefaults;

/** Kết quả trả về cho trang kết quả thanh toán (return URL của VNPay). */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class PaymentResultResponse {
    String bookingId;
    String txnRef;
    PaymentAttemptStatus attemptStatus;
    BookingStatus bookingStatus;
    /** Tiền đã về nhưng không giao được vé; EventHub đã tạo yêu cầu hoàn tiền. */
    boolean refundRequired;
}
