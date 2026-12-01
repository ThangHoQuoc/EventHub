package com.eventhub.eventhub_backend.waitlist.dto.response;

import com.eventhub.eventhub_backend.waitlist.entity.WaitlistEntryStatus;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class WaitlistEntryResponse {

    String id;
    String customerId;
    String ticketTypeId;
    String ticketTypeName;
    String eventId;
    String eventTitle;
    Integer quantity;
    WaitlistEntryStatus status;
    /** Vị trí gần đúng trong hàng (1 = đầu hàng); chỉ có khi đang WAITING. */
    Long position;
    Instant createdAt;
}
