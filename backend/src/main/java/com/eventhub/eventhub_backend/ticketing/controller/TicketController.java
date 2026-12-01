package com.eventhub.eventhub_backend.ticketing.controller;

import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.common.response.ApiResponse;
import com.eventhub.eventhub_backend.common.response.PageResponse;
import com.eventhub.eventhub_backend.ticketing.dto.response.TicketResponse;
import com.eventhub.eventhub_backend.ticketing.service.TicketService;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@RequestMapping("/api/v1/tickets")
public class TicketController {

    private final TicketService ticketService;

    @PreAuthorize("hasRole('CUSTOMER')")
    @GetMapping
    public ApiResponse<PageResponse<TicketResponse>> getMyTickets(Pageable pageable) {
        PageResponse<TicketResponse> response = ticketService.getMyTickets(pageable);

        return ApiResponse.<PageResponse<TicketResponse>>builder()
                .code(ErrorCode.SUCCESS.getCode())
                .message("Tickets retrieved successfully")
                .result(response)
                .build();
    }

    @PreAuthorize("hasRole('CUSTOMER')")
    @GetMapping("/{ticketId}")
    public ApiResponse<TicketResponse> getMyTicket(@PathVariable String ticketId) {
        TicketResponse response = ticketService.getMyTicket(ticketId);

        return ApiResponse.<TicketResponse>builder()
                .code(ErrorCode.SUCCESS.getCode())
                .message("Ticket retrieved successfully")
                .result(response)
                .build();
    }

    @PreAuthorize("hasRole('CUSTOMER')")
    @PostMapping("/{ticketId}/reissue-qr")
    public ApiResponse<TicketResponse> reissueQr(@PathVariable String ticketId) {
        TicketResponse response = ticketService.reissueQr(ticketId);

        return ApiResponse.<TicketResponse>builder()
                .code(ErrorCode.SUCCESS.getCode())
                .message("Ticket QR code reissued; the previous QR code no longer works")
                .result(response)
                .build();
    }

    @PreAuthorize("isAuthenticated()")
    @PostMapping("/{ticketCode}/resend-email")
    public ApiResponse<String> resendTicketEmail(@PathVariable String ticketCode) {
        ticketService.resendTicketEmail(ticketCode);

        return ApiResponse.<String>builder()
                .code(ErrorCode.SUCCESS.getCode())
                .message("Ticket email has been sent successfully")
                .result("Email dispatched for ticket: " + ticketCode)
                .build();
    }
}
