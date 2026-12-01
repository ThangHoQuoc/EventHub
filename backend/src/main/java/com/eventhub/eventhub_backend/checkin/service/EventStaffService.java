package com.eventhub.eventhub_backend.checkin.service;

import com.eventhub.eventhub_backend.checkin.dto.request.InviteStaffRequest;
import com.eventhub.eventhub_backend.checkin.dto.response.EventStaffResponse;

import java.util.List;

public interface EventStaffService {

    List<EventStaffResponse> listStaff(String eventId);

    EventStaffResponse invite(String eventId, InviteStaffRequest request);

    EventStaffResponse revoke(String eventId, String staffId);

    EventStaffResponse accept(String token);
}
