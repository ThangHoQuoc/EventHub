package com.eventhub.eventhub_backend.refund.dto;

import com.eventhub.eventhub_backend.refund.entity.RefundPolicy;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Khách xem trước được hoàn bao nhiêu nếu gửi yêu cầu bây giờ.
 *
 * @param blockedReason lý do không hoàn được (null khi eligible)
 */
@Builder
public record RefundQuoteResponse(String bookingId, RefundPolicy policy, boolean eligible, int percent,
                                  BigDecimal amount, BigDecimal bookingTotal, Instant eventStartAt,
                                  String blockedReason) {
}
