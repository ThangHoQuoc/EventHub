package com.eventhub.eventhub_backend.checkin.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;
import lombok.experimental.FieldDefaults;

/** Quét QR (qrPayload) hoặc gõ tay mã vé (ticketCode, đầy đủ hoặc 10 ký tự rút gọn) tại cổng của eventId. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class CheckInRequest {

    @NotBlank
    String eventId;

    @Size(max = 64)
    String ticketCode;

    @Size(max = 512)
    String qrPayload;
}
