package com.eventhub.eventhub_backend.ticketing.service;

import com.eventhub.eventhub_backend.booking.entity.Booking;
import com.eventhub.eventhub_backend.common.response.PageResponse;
import com.eventhub.eventhub_backend.ticketing.dto.response.TicketResponse;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface TicketService {

    List<TicketResponse> issueTicketsForBooking(Booking booking);

    PageResponse<TicketResponse> getMyTickets(Pageable pageable);

    TicketResponse getMyTicket(String ticketId);

    /** Tăng version QR của vé (QR cũ bị vô hiệu) và gửi lại email kèm QR mới. */
    TicketResponse reissueQr(String ticketId);

    void resendTicketEmail(String ticketCode);
}
