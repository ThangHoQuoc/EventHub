package com.eventhub.eventhub_backend.ticket.dto.request;


import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class CreateTicketTypeRequest {

    @NotBlank
    String name;

    String description;

    @NotNull
    @PositiveOrZero // 0 = vé miễn phí, xác nhận ngay không qua cổng thanh toán
    BigDecimal price;

    @NotNull
    @Positive
    Integer quantity;

}
