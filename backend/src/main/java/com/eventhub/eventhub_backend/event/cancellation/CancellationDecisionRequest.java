package com.eventhub.eventhub_backend.event.cancellation;

import jakarta.validation.constraints.Size;

public record CancellationDecisionRequest(@Size(max = 1000) String note) {
}
