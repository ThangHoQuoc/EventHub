package com.eventhub.eventhub_backend.refund.entity;

/** Vòng đời hoàn tiền. Giai đoạn 2.4 chỉ tạo REQUESTED; các bước sau thuộc mục 2.6 (Refund domain). */
public enum RefundStatus {
    REQUESTED,
    APPROVED,
    PROCESSING,
    SUCCEEDED,
    FAILED
}
