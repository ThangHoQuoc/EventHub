package com.eventhub.eventhub_backend.notification.outbox;

public enum OutboxStatus {
    PENDING,
    SENT,
    /** Hết số lần thử; hiện trên màn admin để xử lý tay. */
    FAILED
}
