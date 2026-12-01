package com.eventhub.eventhub_backend.ticket.repository;

import com.eventhub.eventhub_backend.ticket.entity.TicketType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TicketTypeRepository extends JpaRepository<TicketType,String> {

    List<TicketType> findByEventId(String eventId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select ticketType from TicketType ticketType where ticketType.id = :id")
    Optional<TicketType> findByIdForUpdate(@Param("id") String id);

    @Modifying(flushAutomatically = true)
    @Query("""
            update TicketType ticketType
            set ticketType.soldQuantity = COALESCE(ticketType.soldQuantity, 0) + :quantity
            where ticketType.id = :ticketTypeId
              and ticketType.quantity is not null
              and COALESCE(ticketType.soldQuantity, 0) + ticketType.offeredQuantity + :quantity <= ticketType.quantity
            """)
    int reserveAvailableQuantity(@Param("ticketTypeId") String ticketTypeId, @Param("quantity") int quantity);

    @Query("SELECT COALESCE(SUM(t.soldQuantity), 0) FROM TicketType t")
    long sumSoldQuantity();

    /** Loại vé đã quá hạn bán mà còn người chờ: đóng waitlist. */
    @Query("select distinct t.id from TicketType t, WaitlistEntry e where e.ticketType = t and e.status in :statuses "
            + "and ((t.saleEndAt is not null and t.saleEndAt <= :now) or (t.saleEndAt is null and t.event.startAt <= :now))")
    List<String> findSaleEndedWithWaitlist(@Param("statuses") java.util.Collection<com.eventhub.eventhub_backend.waitlist.entity.WaitlistEntryStatus> statuses,
                                           @Param("now") java.time.Instant now);

    /** Sự kiện hủy: bỏ mọi phần vé đang giữ cho lời mời waitlist. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update TicketType t set t.offeredQuantity = 0 where t.event.id = :eventId")
    int clearOfferedForEvent(@Param("eventId") String eventId);

    @Query("select count(i) > 0 from BookingItem i where i.ticketType.id = :id")
    boolean hasBookings(@Param("id") String id);
}
