package com.eventhub.eventhub_backend.ticketing.repository;

import com.eventhub.eventhub_backend.ticketing.entity.Ticket;
import com.eventhub.eventhub_backend.ticketing.entity.TicketStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TicketRepository extends JpaRepository<Ticket, String> {

    List<Ticket> findByBookingId(String bookingId);

    Page<Ticket> findByCustomerId(String customerId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Ticket> findByTicketCode(String ticketCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Ticket t where t.id = :id")
    Optional<Ticket> findByIdForUpdate(@Param("id") String id);

    /** Mã rút gọn chỉ duy nhất trong phạm vi một sự kiện (thực tế gần như luôn duy nhất toàn hệ thống). */
    List<Ticket> findByShortCodeAndTicketTypeEventId(String shortCode, String eventId);

    long countByTicketTypeEventIdAndStatus(String eventId, TicketStatus status);

    long countByTicketTypeEventId(String eventId);

    /** [ticketTypeId, count] vé theo trạng thái của một sự kiện. */
    @org.springframework.data.jpa.repository.Query("select t.ticketType.id, count(t) from Ticket t "
            + "where t.ticketType.event.id = :eventId and t.status = :status group by t.ticketType.id")
    List<Object[]> countByTicketTypeForEvent(@org.springframework.data.repository.query.Param("eventId") String eventId,
                                             @org.springframework.data.repository.query.Param("status") TicketStatus status);
}
