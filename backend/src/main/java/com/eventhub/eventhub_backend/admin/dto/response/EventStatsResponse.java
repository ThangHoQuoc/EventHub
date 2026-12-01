package com.eventhub.eventhub_backend.admin.dto.response;

import com.eventhub.eventhub_backend.event.entity.EventStatus;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;
import java.util.List;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class EventStatsResponse {

    String eventId;
    String title;
    EventStatus status;
    /** Doanh thu thuần = gross − tiền hoàn. */
    BigDecimal totalRevenue;
    /** Tiền vé của các đơn đã thanh toán (kể cả đơn sau đó được hoàn). */
    BigDecimal grossRevenue;
    /** Tiền hoàn đã duyệt/đang hoàn/đã hoàn. */
    BigDecimal refundedAmount;
    long totalCapacity;
    /** Vé đã thanh toán. */
    long totalSold;
    long totalHeld;
    long totalOffered;
    long totalRefunded;
    double occupancyRate;
    long checkedInTickets;
    long waitingCount;
    List<TicketTypeStatsDto> ticketTypes;
}
