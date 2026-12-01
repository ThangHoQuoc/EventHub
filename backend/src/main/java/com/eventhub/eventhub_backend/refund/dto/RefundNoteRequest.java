package com.eventhub.eventhub_backend.refund.dto;

import jakarta.validation.constraints.Size;

/** Ghi chú kèm yêu cầu/duyệt/từ chối hoàn tiền. */
public record RefundNoteRequest(@Size(max = 1000) String note) {
}
