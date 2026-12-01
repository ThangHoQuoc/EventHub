package com.eventhub.eventhub_backend.checkin.dto.response;

import com.eventhub.eventhub_backend.event.entity.EventStatus;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.time.Instant;

/** Một sự kiện mà người dùng hiện tại được quyền soát vé. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class CheckInEventResponse {

    String id;
    String title;
    String location;
    Instant startAt;
    Instant endAt;
    Instant opensAt;
    EventStatus status;
    /** OWNER, STAFF hoặc ADMIN. */
    String access;
    long issuedTickets;
    long checkedInTickets;
}
