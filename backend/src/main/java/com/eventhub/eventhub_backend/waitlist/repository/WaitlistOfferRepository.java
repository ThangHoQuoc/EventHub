package com.eventhub.eventhub_backend.waitlist.repository;

import com.eventhub.eventhub_backend.waitlist.entity.WaitlistOffer;
import com.eventhub.eventhub_backend.waitlist.entity.WaitlistOfferStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface WaitlistOfferRepository extends JpaRepository<WaitlistOffer, String> {

    boolean existsByWaitlistEntryIdAndStatus(String waitlistEntryId, WaitlistOfferStatus status);

    Optional<WaitlistOffer> findFirstByWaitlistEntryIdAndStatus(String waitlistEntryId, WaitlistOfferStatus status);

    List<WaitlistOffer> findByTicketTypeIdAndStatus(String ticketTypeId, WaitlistOfferStatus status);

    Page<WaitlistOffer> findByWaitlistEntryCustomerId(String customerId, Pageable pageable);

    @Query("select o.ticketType.id from WaitlistOffer o where o.id = :id")
    Optional<String> findTicketTypeIdById(@Param("id") String id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from WaitlistOffer o where o.id = :id")
    Optional<WaitlistOffer> findByIdForUpdate(@Param("id") String id);

    @Query("select coalesce(sum(o.quantity), 0) from WaitlistOffer o where o.ticketType.id = :typeId and o.status = :status")
    long sumQuantityByTicketTypeAndStatus(@Param("typeId") String typeId,
                                        @Param("status") WaitlistOfferStatus status);

    @Query("select distinct o.ticketType.id from WaitlistOffer o where o.status = :status and o.expiresAt <= :cutoff order by o.ticketType.id")
    List<String> findExpiredTicketTypeIds(@Param("status") WaitlistOfferStatus status,
                                         @Param("cutoff") Instant cutoff);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<WaitlistOffer> findByTicketTypeIdAndStatusAndExpiresAtLessThanEqualOrderByIdAsc(
            String ticketTypeId, WaitlistOfferStatus status, Instant expiresAt);

    /** Đóng danh sách chờ khi sự kiện bị hủy. */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update WaitlistOffer x set x.status = :target, x.updatedAt = CURRENT_TIMESTAMP where x.status in :from "
            + "and x.ticketType.id in (select t.id from TicketType t where t.event.id = :eventId)")
    int closeForEvent(@Param("eventId") String eventId,
                      @Param("from") java.util.Collection<com.eventhub.eventhub_backend.waitlist.entity.WaitlistOfferStatus> from,
                      @Param("target") com.eventhub.eventhub_backend.waitlist.entity.WaitlistOfferStatus target);
}
