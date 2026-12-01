package com.eventhub.eventhub_backend.event.cancellation;

import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.common.response.ApiResponse;
import com.eventhub.eventhub_backend.common.response.PageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/event-cancellations")
@PreAuthorize("hasRole('ADMIN')")
public class AdminEventCancellationController {

    private final EventCancellationService service;

    @GetMapping
    public ApiResponse<PageResponse<EventCancellationResponse>> list(@RequestParam(required = false) List<EventCancellationStatus> status,
                                                                     @RequestParam(defaultValue = "0") int page,
                                                                     @RequestParam(defaultValue = "20") int size) {
        Page<EventCancellationResponse> result = service.list(status, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
        return ok("Event cancellations retrieved", PageResponse.<EventCancellationResponse>builder()
                .content(result.getContent())
                .page(result.getNumber())
                .size(result.getSize())
                .totalElements(result.getTotalElements())
                .totalPages(result.getTotalPages())
                .first(result.isFirst())
                .last(result.isLast())
                .build());
    }

    @PostMapping("/{id}/approve")
    public ApiResponse<EventCancellationResponse> approve(@PathVariable String id,
                                                          @Valid @RequestBody(required = false) CancellationDecisionRequest request) {
        return ok("Event cancellation approved", service.approve(id, request == null ? null : request.note()));
    }

    @PostMapping("/{id}/reject")
    public ApiResponse<EventCancellationResponse> reject(@PathVariable String id,
                                                         @Valid @RequestBody(required = false) CancellationDecisionRequest request) {
        return ok("Event cancellation rejected", service.reject(id, request == null ? null : request.note()));
    }

    private static <T> ApiResponse<T> ok(String message, T result) {
        return ApiResponse.<T>builder().code(ErrorCode.SUCCESS.getCode()).message(message).result(result).build();
    }
}
