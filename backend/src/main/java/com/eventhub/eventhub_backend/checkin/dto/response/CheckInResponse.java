package com.eventhub.eventhub_backend.checkin.dto.response;

import com.eventhub.eventhub_backend.checkin.entity.CheckInResult;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.time.Instant;

/**
 * Kết quả có cấu trúc của một lượt quét. Lượt bị từ chối vẫn trả HTTP 200 với {@code result} khác OK,
 * để máy quét hiện đúng màu/âm thanh; lỗi quyền hoặc request sai mới trả 4xx.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class CheckInResponse {

    CheckInResult result;
    String message;
    String eventId;
    String ticketId;
    String ticketCode;
    String ticketTypeName;
    String customerName;
    /** Sự kiện của vé, khi khác sự kiện đang soát (WRONG_EVENT). */
    String ticketEventTitle;
    Instant checkedInAt;
    String checkedInByName;
    /** Còn hoàn tác được tới lúc này (chỉ khi result = OK). */
    Instant undoableUntil;
    Instant opensAt;
}
