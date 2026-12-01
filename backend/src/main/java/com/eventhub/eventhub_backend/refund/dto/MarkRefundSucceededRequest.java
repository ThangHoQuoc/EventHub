package com.eventhub.eventhub_backend.refund.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Admin xác nhận đã hoàn tay (chuyển khoản hoặc thao tác trên trang merchant VNPay). */
public record MarkRefundSucceededRequest(@NotBlank @Size(max = 255) String providerRef, @Size(max = 1000) String note) {
}
