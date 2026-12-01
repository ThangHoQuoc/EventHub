package com.eventhub.eventhub_backend.checkin.dto.response;

import com.eventhub.eventhub_backend.checkin.entity.EventStaffStatus;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class EventStaffResponse {

    String id;
    String eventId;
    String eventTitle;
    String email;
    String fullName;
    EventStaffStatus status;
    Instant invitedAt;
    Instant inviteExpiresAt;
    Instant acceptedAt;
}
