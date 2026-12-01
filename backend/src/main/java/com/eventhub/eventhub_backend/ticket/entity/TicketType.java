package com.eventhub.eventhub_backend.ticket.entity;


import com.eventhub.eventhub_backend.common.entity.BaseEntity;
import com.eventhub.eventhub_backend.event.entity.Event;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.math.BigDecimal;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@Entity
@Table(name = "ticket_types")
public class TicketType extends BaseEntity {

    String name;
    String description;
    BigDecimal price;
    Integer quantity;
    /** Đã bán + đang giữ cho đơn chờ thanh toán. */
    Integer soldQuantity;

    /** Đang giữ cho lời mời waitlist chưa trả lời; không bán công khai phần này. */
    @Builder.Default
    @jakarta.persistence.Column(name = "offered_quantity", nullable = false)
    Integer offeredQuantity = 0;

    /** Mở bán từ lúc này; null = ngay khi sự kiện được công khai. */
    @jakarta.persistence.Column(name = "sale_start_at")
    java.time.Instant saleStartAt;

    /** Đóng bán lúc này; null = lúc sự kiện bắt đầu. */
    @jakarta.persistence.Column(name = "sale_end_at")
    java.time.Instant saleEndAt;

    @Builder.Default
    @jakarta.persistence.Column(name = "sales_paused", nullable = false)
    Boolean salesPaused = false;

    /** Không hiện trong danh sách công khai (vé mời, vé nội bộ), vẫn mua được bằng link trực tiếp. */
    @Builder.Default
    @jakarta.persistence.Column(nullable = false)
    Boolean hidden = false;

    @ManyToOne
    @JoinColumn(name = "event_id")
    Event event;


    /** Còn bán công khai được: tổng trừ đã bán/đang giữ và phần đang giữ cho waitlist. */
    public int publicAvailable() {
        int total = quantity == null ? 0 : quantity;
        int sold = soldQuantity == null ? 0 : soldQuantity;
        int offered = offeredQuantity == null ? 0 : offeredQuantity;
        return Math.max(0, total - sold - offered);
    }

    /** Hạn đóng bán thực tế: saleEndAt, hoặc giờ bắt đầu sự kiện. */
    public java.time.Instant effectiveSaleEnd() {
        if (saleEndAt != null) {
            return saleEndAt;
        }
        return event == null ? null : event.getStartAt();
    }

    /** null khi đang trong cửa sổ bán; ngược lại là mã lỗi phù hợp. */
    public com.eventhub.eventhub_backend.common.exception.ErrorCode saleBlockedReason(java.time.Instant at) {
        if (Boolean.TRUE.equals(salesPaused)) {
            return com.eventhub.eventhub_backend.common.exception.ErrorCode.TICKET_SALE_PAUSED;
        }
        if (saleStartAt != null && at.isBefore(saleStartAt)) {
            return com.eventhub.eventhub_backend.common.exception.ErrorCode.TICKET_SALE_NOT_STARTED;
        }
        java.time.Instant end = effectiveSaleEnd();
        if (end != null && !at.isBefore(end)) {
            return com.eventhub.eventhub_backend.common.exception.ErrorCode.TICKET_SALE_ENDED;
        }
        return null;
    }
}
