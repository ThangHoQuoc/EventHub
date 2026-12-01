package com.eventhub.eventhub_backend.event.cancellation;

/** REQUESTED → APPROVED → COMPLETED, hoặc REQUESTED → REJECTED. */
public enum EventCancellationStatus {
    REQUESTED,
    APPROVED,
    REJECTED,
    COMPLETED
}
