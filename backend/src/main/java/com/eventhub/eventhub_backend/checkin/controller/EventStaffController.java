package com.eventhub.eventhub_backend.checkin.controller;

import com.eventhub.eventhub_backend.checkin.dto.request.InviteStaffRequest;
import com.eventhub.eventhub_backend.checkin.dto.response.EventStaffResponse;
import com.eventhub.eventhub_backend.checkin.service.EventStaffService;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.common.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Organizer quản lý nhân viên soát vé của sự kiện mình (đường dẫn /organizer/** chỉ mở cho ORGANIZER, ADMIN). */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/organizer/events/{eventId}/staff")
@PreAuthorize("hasAnyRole('ADMIN', 'ORGANIZER')")
public class EventStaffController {

    private final EventStaffService eventStaffService;

    @GetMapping
    public ApiResponse<List<EventStaffResponse>> list(@PathVariable String eventId) {
        return ok("Event staff retrieved successfully", eventStaffService.listStaff(eventId));
    }

    @PostMapping
    public ApiResponse<EventStaffResponse> invite(@PathVariable String eventId, @Valid @RequestBody InviteStaffRequest request) {
        return ok("Invitation sent", eventStaffService.invite(eventId, request));
    }

    @DeleteMapping("/{staffId}")
    public ApiResponse<EventStaffResponse> revoke(@PathVariable String eventId, @PathVariable String staffId) {
        return ok("Staff access revoked", eventStaffService.revoke(eventId, staffId));
    }

    private static <T> ApiResponse<T> ok(String message, T result) {
        return ApiResponse.<T>builder().code(ErrorCode.SUCCESS.getCode()).message(message).result(result).build();
    }
}
