package com.eventhub.eventhub_backend.refund.controller;

import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.common.response.ApiResponse;
import com.eventhub.eventhub_backend.common.response.PageResponse;
import com.eventhub.eventhub_backend.refund.dto.MarkRefundSucceededRequest;
import com.eventhub.eventhub_backend.refund.dto.RefundNoteRequest;
import com.eventhub.eventhub_backend.refund.dto.RefundResponse;
import com.eventhub.eventhub_backend.refund.entity.RefundStatus;
import com.eventhub.eventhub_backend.refund.service.RefundService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Admin xem và xử lý yêu cầu hoàn tiền. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/refunds")
@PreAuthorize("hasRole('ADMIN')")
public class AdminRefundController {

    private final RefundService refundService;

    @GetMapping
    public ApiResponse<PageResponse<RefundResponse>> list(@RequestParam(required = false) List<RefundStatus> status,
                                                          @RequestParam(defaultValue = "0") int page,
                                                          @RequestParam(defaultValue = "20") int size) {
        Page<RefundResponse> result = refundService.list(status, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
        return ok("Refunds retrieved", PageResponse.<RefundResponse>builder()
                .content(result.getContent())
                .page(result.getNumber())
                .size(result.getSize())
                .totalElements(result.getTotalElements())
                .totalPages(result.getTotalPages())
                .first(result.isFirst())
                .last(result.isLast())
                .build());
    }

    @PostMapping("/{refundId}/approve")
    public ApiResponse<RefundResponse> approve(@PathVariable String refundId, @Valid @RequestBody(required = false) RefundNoteRequest request) {
        return ok("Refund approved", refundService.approve(refundId, request == null ? null : request.note()));
    }

    @PostMapping("/{refundId}/reject")
    public ApiResponse<RefundResponse> reject(@PathVariable String refundId, @Valid @RequestBody(required = false) RefundNoteRequest request) {
        return ok("Refund rejected", refundService.reject(refundId, request == null ? null : request.note()));
    }

    @PostMapping("/{refundId}/retry")
    public ApiResponse<RefundResponse> retry(@PathVariable String refundId) {
        return ok("Refund queued for retry", refundService.retry(refundId));
    }

    @PostMapping("/{refundId}/mark-succeeded")
    public ApiResponse<RefundResponse> markSucceeded(@PathVariable String refundId,
                                                     @Valid @RequestBody MarkRefundSucceededRequest request) {
        return ok("Refund marked as succeeded", refundService.markSucceeded(refundId, request.providerRef(), request.note()));
    }

    private static <T> ApiResponse<T> ok(String message, T result) {
        return ApiResponse.<T>builder().code(ErrorCode.SUCCESS.getCode()).message(message).result(result).build();
    }
}
