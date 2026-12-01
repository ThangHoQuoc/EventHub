package com.eventhub.eventhub_backend.checkin.service;

import com.eventhub.eventhub_backend.checkin.dto.request.CheckInRequest;
import com.eventhub.eventhub_backend.checkin.dto.request.UndoCheckInRequest;
import com.eventhub.eventhub_backend.checkin.dto.response.CheckInEventResponse;
import com.eventhub.eventhub_backend.checkin.dto.response.CheckInResponse;

import java.util.List;

public interface CheckInService {

    CheckInResponse scan(CheckInRequest request);

    CheckInResponse undo(String ticketId, UndoCheckInRequest request);

    List<CheckInEventResponse> myCheckInEvents();

    CheckInEventResponse eventSummary(String eventId);
}
