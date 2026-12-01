package com.eventhub.eventhub_backend.ticket.dto.response;


import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class TicketTypeResponse {
    String id;
    String eventId;
    String name;
    String description;
    BigDecimal price;
    Integer quantity;
    Integer soldQuantity;
    /** Còn bán công khai: tổng trừ đã bán/đang giữ và phần đang giữ cho waitlist. */
    Integer availableQuantity;
    /** Đang giữ cho lời mời waitlist. */
    Integer offeredQuantity;
    java.time.Instant saleStartAt;
    java.time.Instant saleEndAt;
    Boolean salesPaused;
    Boolean hidden;
    /** ON_SALE, NOT_STARTED, ENDED, PAUSED. */
    String saleStatus;
}
