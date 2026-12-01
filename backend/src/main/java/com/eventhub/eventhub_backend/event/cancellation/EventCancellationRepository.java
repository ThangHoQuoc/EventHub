package com.eventhub.eventhub_backend.event.cancellation;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EventCancellationRepository extends JpaRepository<EventCancellation, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from EventCancellation c where c.id = :id")
    Optional<EventCancellation> findByIdForUpdate(@Param("id") String id);

    Optional<EventCancellation> findFirstByEventIdAndStatusIn(String eventId, Collection<EventCancellationStatus> statuses);

    List<EventCancellation> findByEventIdOrderByCreatedAtDesc(String eventId);

    Page<EventCancellation> findByStatusInOrderByCreatedAtDesc(Collection<EventCancellationStatus> statuses, Pageable pageable);

    Page<EventCancellation> findAllByOrderByCreatedAtDesc(Pageable pageable);

    @Query("select c.id from EventCancellation c where c.status = :status order by c.createdAt asc")
    List<String> findIdsByStatus(@Param("status") EventCancellationStatus status);
}
