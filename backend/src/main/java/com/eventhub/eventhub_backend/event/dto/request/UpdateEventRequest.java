package com.eventhub.eventhub_backend.event.dto.request;

import lombok.*;
import lombok.experimental.FieldDefaults;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class UpdateEventRequest {


    String title;

    String description;

    String thumbnailUrl;

    String category;

    String location;

    Instant startAt;

    Instant endAt;

    /** Tối đa vé mỗi khách cho sự kiện (1 đến 100). Bỏ trống khi tạo thì dùng mặc định 10. */
    @jakarta.validation.constraints.Min(1)
    @jakarta.validation.constraints.Max(100)
    Integer maxTicketsPerCustomer;
}
