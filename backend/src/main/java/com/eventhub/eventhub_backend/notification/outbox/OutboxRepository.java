package com.eventhub.eventhub_backend.notification.outbox;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface OutboxRepository extends JpaRepository<OutboxMessage, String> {

    @Query("select m.id from OutboxMessage m where m.status = :status and m.nextAttemptAt <= :now order by m.nextAttemptAt asc")
    List<String> findDueIds(@Param("status") OutboxStatus status, @Param("now") Instant now, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from OutboxMessage m where m.id = :id")
    Optional<OutboxMessage> findByIdForUpdate(@Param("id") String id);

    boolean existsByDedupeKey(String dedupeKey);

    long countByStatus(OutboxStatus status);

    List<OutboxMessage> findByStatusOrderByCreatedAtDesc(OutboxStatus status, Pageable pageable);

    List<OutboxMessage> findByRecipientOrderByCreatedAtAsc(String recipient);
}
