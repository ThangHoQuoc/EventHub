package com.eventhub.eventhub_backend.checkin.controller;

import com.eventhub.eventhub_backend.checkin.dto.request.AcceptStaffInviteRequest;
import com.eventhub.eventhub_backend.checkin.dto.request.CheckInRequest;
import com.eventhub.eventhub_backend.checkin.dto.request.UndoCheckInRequest;
import com.eventhub.eventhub_backend.checkin.dto.response.CheckInEventResponse;
import com.eventhub.eventhub_backend.checkin.dto.response.CheckInResponse;
import com.eventhub.eventhub_backend.checkin.dto.response.EventStaffResponse;
import com.eventhub.eventhub_backend.checkin.service.CheckInService;
import com.eventhub.eventhub_backend.checkin.service.EventStaffService;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.common.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Trạm soát vé. Mọi tài khoản đăng nhập đều gọi được; quyền thật (admin, organizer sở hữu sự kiện,
 * nhân viên soát vé của sự kiện) được kiểm tra theo từng eventId trong service.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/check-in")
@PreAuthorize("isAuthenticated()")
public class CheckInController {

    private final CheckInService checkInService;
    private final EventStaffService eventStaffService;

    @GetMapping("/events")
    public ApiResponse<List<CheckInEventResponse>> myEvents() {
        return ok("Check-in events retrieved successfully", checkInService.myCheckInEvents());
    }

    @GetMapping("/events/{eventId}")
    public ApiResponse<CheckInEventResponse> eventSummary(@PathVariable String eventId) {
        return ok("Check-in summary retrieved successfully", checkInService.eventSummary(eventId));
    }

    @PostMapping("/scan")
    public ApiResponse<CheckInResponse> scan(@Valid @RequestBody CheckInRequest request) {
        CheckInResponse response = checkInService.scan(request);
        return ok(response.getMessage(), response);
    }

    @PostMapping("/tickets/{ticketId}/undo")
    public ApiResponse<CheckInResponse> undo(@PathVariable String ticketId, @Valid @RequestBody UndoCheckInRequest request) {
        CheckInResponse response = checkInService.undo(ticketId, request);
        return ok(response.getMessage(), response);
    }

    @PostMapping("/invites/accept")
    public ApiResponse<EventStaffResponse> acceptInvite(@Valid @RequestBody AcceptStaffInviteRequest request) {
        return ok("Staff invitation accepted", eventStaffService.accept(request.getToken()));
    }

    private static <T> ApiResponse<T> ok(String message, T result) {
        return ApiResponse.<T>builder().code(ErrorCode.SUCCESS.getCode()).message(message).result(result).build();
    }
}
