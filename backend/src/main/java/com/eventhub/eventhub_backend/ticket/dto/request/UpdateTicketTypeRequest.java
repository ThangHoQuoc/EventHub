package com.eventhub.eventhub_backend.ticket.dto.request;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class UpdateTicketTypeRequest {

    @Size(min = 1, max = 100)
    String name;

    String description;

    @PositiveOrZero // 0 = vé miễn phí, xác nhận ngay không qua cổng thanh toán
    BigDecimal price;

    @Positive
    Integer quantity;

    java.time.Instant saleStartAt;

    java.time.Instant saleEndAt;

    /** true = tạm dừng bán, false = mở lại. */
    Boolean salesPaused;

    Boolean hidden;
}
