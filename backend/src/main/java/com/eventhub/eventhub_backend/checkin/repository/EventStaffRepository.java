package com.eventhub.eventhub_backend.checkin.repository;

import com.eventhub.eventhub_backend.checkin.entity.EventStaff;
import com.eventhub.eventhub_backend.checkin.entity.EventStaffStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface EventStaffRepository extends JpaRepository<EventStaff, String> {

    List<EventStaff> findByEventIdOrderByCreatedAtAsc(String eventId);

    Optional<EventStaff> findByEventIdAndEmail(String eventId, String email);

    Optional<EventStaff> findByInviteTokenHash(String inviteTokenHash);

    boolean existsByEventIdAndUserIdAndStatus(String eventId, String userId, EventStaffStatus status);

    List<EventStaff> findByUserIdAndStatus(String userId, EventStaffStatus status);
}
