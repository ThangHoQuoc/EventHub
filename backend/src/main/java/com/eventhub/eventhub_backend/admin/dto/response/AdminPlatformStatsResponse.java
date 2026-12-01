package com.eventhub.eventhub_backend.admin.dto.response;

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
public class AdminPlatformStatsResponse {

    /** Doanh thu thuần = gross − tiền hoàn. */
    BigDecimal totalRevenue;
    BigDecimal grossRevenue;
    BigDecimal refundedAmount;
    /** Vé đã thanh toán (không gồm vé đang giữ). */
    long totalTicketsSold;
    long totalTicketsHeld;
    long totalActiveEvents;
    long totalUsers;
    List<TopEventStatsDto> topEvents;
}
