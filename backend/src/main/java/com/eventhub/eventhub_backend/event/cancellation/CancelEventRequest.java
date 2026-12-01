package com.eventhub.eventhub_backend.event.cancellation;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CancelEventRequest(@NotBlank(message = "Reason is required") @Size(max = 1000) String reason) {
}
