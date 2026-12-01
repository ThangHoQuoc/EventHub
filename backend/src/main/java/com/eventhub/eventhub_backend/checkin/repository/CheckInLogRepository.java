package com.eventhub.eventhub_backend.checkin.repository;

import com.eventhub.eventhub_backend.checkin.entity.CheckInAction;
import com.eventhub.eventhub_backend.checkin.entity.CheckInLog;
import com.eventhub.eventhub_backend.checkin.entity.CheckInResult;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CheckInLogRepository extends JpaRepository<CheckInLog, String> {

    List<CheckInLog> findByTicketIdOrderByCreatedAtAsc(String ticketId);

    long countByEventIdAndActionAndResult(String eventId, CheckInAction action, CheckInResult result);
}
