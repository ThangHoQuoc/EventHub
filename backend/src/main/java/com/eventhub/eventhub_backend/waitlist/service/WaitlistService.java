package com.eventhub.eventhub_backend.waitlist.service;

import com.eventhub.eventhub_backend.common.response.PageResponse;
import com.eventhub.eventhub_backend.waitlist.dto.request.JoinWaitlistRequest;
import com.eventhub.eventhub_backend.waitlist.dto.response.WaitlistEntryResponse;
import org.springframework.data.domain.Pageable;

public interface WaitlistService {

    WaitlistEntryResponse joinWaitlist(String ticketTypeId, JoinWaitlistRequest request);

    PageResponse<WaitlistEntryResponse> getMyWaitlist(Pageable pageable);

    /** Khách rời hàng chờ. Đang có lời mời thì lời mời bị bỏ và phần vé giữ được trả lại. */
    WaitlistEntryResponse leaveWaitlist(String entryId);

    /** Đóng hàng chờ của một loại vé đã hết cửa sổ bán. @return số người bị đóng */
    int closeWaitlistForTicketType(String ticketTypeId);
}
