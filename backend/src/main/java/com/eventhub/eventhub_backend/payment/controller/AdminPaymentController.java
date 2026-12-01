package com.eventhub.eventhub_backend.payment.controller;

import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.common.response.ApiResponse;
import com.eventhub.eventhub_backend.payment.dto.response.PaymentAttemptResponse;
import com.eventhub.eventhub_backend.payment.service.VnpayPaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** CSKH tra mọi lần thanh toán (và yêu cầu hoàn tiền kèm theo) của một booking. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/bookings")
@PreAuthorize("hasRole('ADMIN')")
public class AdminPaymentController {

    private final VnpayPaymentService vnpayPaymentService;

    @GetMapping("/{bookingId}/payment-attempts")
    public ApiResponse<List<PaymentAttemptResponse>> getPaymentAttempts(@PathVariable String bookingId) {
        return ApiResponse.<List<PaymentAttemptResponse>>builder()
                .code(ErrorCode.SUCCESS.getCode())
                .message("Payment attempts retrieved successfully")
                .result(vnpayPaymentService.getAttempts(bookingId))
                .build();
    }
}
