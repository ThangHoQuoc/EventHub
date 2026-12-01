package com.eventhub.eventhub_backend.checkin.entity;

/** Kết quả một lượt quét tại cổng (mục 3.2). Chỉ {@link #OK} làm đổi trạng thái vé. */
public enum CheckInResult {
    OK,
    ALREADY_USED,
    WRONG_EVENT,
    CANCELLED,
    NOT_FOUND,
    /** QR bị sửa, chữ ký sai, hoặc QR cũ đã bị thay khi khách cấp lại. */
    INVALID_QR,
    TOO_EARLY,
    /** Sự kiện chưa/không còn PUBLISHED, hoặc đã qua giờ kết thúc. */
    EVENT_CLOSED,
    /** Dòng log của một lần hoàn tác check-in. */
    UNDONE
}
