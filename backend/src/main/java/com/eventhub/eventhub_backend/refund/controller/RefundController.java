package com.eventhub.eventhub_backend.refund.controller;

import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.common.response.ApiResponse;
import com.eventhub.eventhub_backend.refund.dto.RefundNoteRequest;
import com.eventhub.eventhub_backend.refund.dto.RefundQuoteResponse;
import com.eventhub.eventhub_backend.refund.dto.RefundResponse;
import com.eventhub.eventhub_backend.refund.service.RefundService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Khách xem mức hoàn và gửi yêu cầu hoàn cho đơn của mình. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/bookings/{bookingId}")
@PreAuthorize("hasAnyRole('CUSTOMER', 'ADMIN')")
public class RefundController {

    private final RefundService refundService;

    @GetMapping("/refund-quote")
    public ApiResponse<RefundQuoteResponse> quote(@PathVariable String bookingId) {
        return ok("Refund quote", refundService.quote(bookingId));
    }

    @PostMapping("/refund-requests")
    public ApiResponse<RefundResponse> request(@PathVariable String bookingId,
                                               @Valid @RequestBody(required = false) RefundNoteRequest request) {
        return ok("Refund requested", refundService.request(bookingId, request == null ? null : request.note()));
    }

    @GetMapping("/refunds")
    public ApiResponse<List<RefundResponse>> list(@PathVariable String bookingId) {
        return ok("Refunds retrieved", refundService.listForBooking(bookingId));
    }

    private static <T> ApiResponse<T> ok(String message, T result) {
        return ApiResponse.<T>builder().code(ErrorCode.SUCCESS.getCode()).message(message).result(result).build();
    }
}
