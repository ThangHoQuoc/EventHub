package com.eventhub.eventhub_backend.event.dto.request;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class CreateEventRequest {

    @NotBlank
    String title;

    @NotBlank
    String description;

    String thumbnailUrl;

    String category;

    @NotBlank
    String location;

    @NotNull
    @Future
    Instant startAt;

    @NotNull
    @Future
    Instant endAt;

    /** Tối đa vé mỗi khách cho sự kiện (1 đến 100). Bỏ trống khi tạo thì dùng mặc định 10. */
    @jakarta.validation.constraints.Min(1)
    @jakarta.validation.constraints.Max(100)
    Integer maxTicketsPerCustomer;

    /** Chính sách hoàn vé khi khách đổi ý (NO_REFUND, FLEXIBLE, STANDARD). Sự kiện bị hủy luôn hoàn 100%. */
    com.eventhub.eventhub_backend.refund.entity.RefundPolicy refundPolicy;
}
