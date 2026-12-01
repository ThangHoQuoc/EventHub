package com.eventhub.eventhub_backend.checkin.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;
import lombok.experimental.FieldDefaults;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class UndoCheckInRequest {

    @NotBlank
    String eventId;

    @NotBlank
    @Size(max = 300)
    String reason;
}
