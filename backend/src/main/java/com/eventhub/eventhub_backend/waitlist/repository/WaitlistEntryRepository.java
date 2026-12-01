package com.eventhub.eventhub_backend.waitlist.repository;

import com.eventhub.eventhub_backend.waitlist.entity.WaitlistEntry;
import com.eventhub.eventhub_backend.waitlist.entity.WaitlistEntryStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.Optional;
import java.util.List;

public interface WaitlistEntryRepository extends JpaRepository<WaitlistEntry, String> {

    boolean existsByCustomerIdAndTicketTypeIdAndStatusIn(
            String customerId,
            String ticketTypeId,
            Collection<WaitlistEntryStatus> statuses
    );

    Page<WaitlistEntry> findByCustomerId(String customerId, Pageable pageable);

    @Query("select e.ticketType.id from WaitlistEntry e where e.id = :id")
    Optional<String> findTicketTypeIdById(@Param("id") String id);

    @Query("select distinct e.ticketType.id from WaitlistEntry e where e.status = :status order by e.ticketType.id")
    List<String> findWaitingTicketTypeIds(@Param("status") WaitlistEntryStatus status);

    Optional<WaitlistEntry> findFirstByTicketTypeIdAndStatusAndQuantityLessThanEqualOrderByCreatedAtAscIdAsc(
            String ticketTypeId,
            WaitlistEntryStatus status,
            Integer quantity
    );

    boolean existsByTicketTypeIdAndStatusAndQuantityLessThanEqual(String ticketTypeId, WaitlistEntryStatus status, Integer quantity);

    /** Vị trí gần đúng trong hàng: số người chờ cùng loại vé vào hàng trước. */
    @Query("select count(e) from WaitlistEntry e where e.ticketType.id = :typeId and e.status = :status "
            + "and (e.createdAt < :createdAt or (e.createdAt = :createdAt and e.id < :id))")
    long countAhead(@Param("typeId") String typeId, @Param("status") WaitlistEntryStatus status,
                    @Param("createdAt") java.time.Instant createdAt, @Param("id") String id);

    @Query("select e.id from WaitlistEntry e where e.ticketType.id = :typeId and e.status in :statuses")
    List<String> findIdsByTicketTypeAndStatusIn(@Param("typeId") String typeId, @Param("statuses") Collection<WaitlistEntryStatus> statuses);

    long countByTicketTypeIdAndStatus(String ticketTypeId, WaitlistEntryStatus status);

    long countByTicketTypeEventIdAndStatus(String eventId, WaitlistEntryStatus status);

    /** Đóng danh sách chờ khi sự kiện bị hủy. */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update WaitlistEntry x set x.status = :target, x.updatedAt = CURRENT_TIMESTAMP where x.status in :from "
            + "and x.ticketType.id in (select t.id from TicketType t where t.event.id = :eventId)")
    int closeForEvent(@Param("eventId") String eventId,
                      @Param("from") java.util.Collection<com.eventhub.eventhub_backend.waitlist.entity.WaitlistEntryStatus> from,
                      @Param("target") com.eventhub.eventhub_backend.waitlist.entity.WaitlistEntryStatus target);
}
