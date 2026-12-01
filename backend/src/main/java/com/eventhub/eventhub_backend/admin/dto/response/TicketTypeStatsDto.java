package com.eventhub.eventhub_backend.admin.dto.response;

import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class TicketTypeStatsDto {

    String ticketTypeId;
    String name;
    BigDecimal price;
    int quantity;
    /** Đã thanh toán (đơn CONFIRMED). Không còn gồm vé đang giữ. */
    int soldQuantity;
    /** Đang giữ cho đơn chờ thanh toán. */
    int heldQuantity;
    /** Đang giữ cho lời mời waitlist. */
    int offeredQuantity;
    int checkedInQuantity;
    /** Đã hoàn (đơn REFUNDED). */
    int refundedQuantity;
    int availableQuantity;
    double occupancyRate;
}
