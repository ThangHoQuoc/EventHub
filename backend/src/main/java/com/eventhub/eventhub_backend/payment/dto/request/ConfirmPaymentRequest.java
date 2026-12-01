package com.eventhub.eventhub_backend.payment.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.*;
import lombok.experimental.FieldDefaults;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class ConfirmPaymentRequest {

    @NotBlank(message = "Booking id is required")
    String bookingId;

    @NotBlank(message = "Payment provider is required")
    String provider;

    @NotBlank(message = "Provider transaction id is required")
    String providerTransactionId;

    /** Số tiền admin thấy đã nhận; phải khớp tổng đơn. */
    @NotNull(message = "Amount is required")
    @Positive(message = "Amount must be positive")
    java.math.BigDecimal amount;

    /** Vì sao phải xác nhận tay (ví dụ: khách chuyển khoản, IPN lỗi và đối soát không ra). Ghi vào audit log. */
    @NotBlank(message = "Reason is required")
    @Size(max = 500, message = "Reason must be at most 500 characters")
    String reason;
}
