package com.eventhub.eventhub_backend.event.dto.response;

import com.eventhub.eventhub_backend.event.entity.EventStatus;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class EventResponse {

    String id;

    String title;

    String description;

    String thumbnailUrl;

    String category;

    String location;

    Instant startAt;

    Instant endAt;

    EventStatus status;

    String organizerId;

    Integer maxTicketsPerCustomer;

    com.eventhub.eventhub_backend.refund.entity.RefundPolicy refundPolicy;

    Instant createdAt;

    Instant updatedAt;
}
