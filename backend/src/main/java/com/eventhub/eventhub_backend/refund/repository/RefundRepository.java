package com.eventhub.eventhub_backend.refund.repository;

import com.eventhub.eventhub_backend.refund.entity.Refund;
import com.eventhub.eventhub_backend.refund.entity.RefundReason;
import com.eventhub.eventhub_backend.refund.entity.RefundStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RefundRepository extends JpaRepository<Refund, String> {

    /** Yêu cầu hoàn còn hiệu lực (không tính yêu cầu bị từ chối) của một lần thanh toán. */
    @Query("select r from Refund r where r.paymentAttempt.id = :attemptId and r.status <> com.eventhub.eventhub_backend.refund.entity.RefundStatus.REJECTED")
    Optional<Refund> findActiveByPaymentAttemptId(@Param("attemptId") String attemptId);

    List<Refund> findByBookingIdOrderByCreatedAtAsc(String bookingId);

    boolean existsByBookingIdAndReason(String bookingId, RefundReason reason);

    boolean existsByBookingIdAndReasonAndStatusIn(String bookingId, RefundReason reason, Collection<RefundStatus> statuses);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Refund r where r.id = :id")
    Optional<Refund> findByIdForUpdate(@Param("id") String id);

    Page<Refund> findByStatusInOrderByCreatedAtDesc(Collection<RefundStatus> statuses, Pageable pageable);

    Page<Refund> findAllByOrderByCreatedAtDesc(Pageable pageable);

    /** Hoàn tiền đến lượt gọi cổng: đã duyệt, tới giờ thử, và lần thanh toán đi qua một cổng có API hoàn. */
    @Query("select r.id from Refund r where r.status in :statuses and (r.nextAttemptAt is null or r.nextAttemptAt <= :now) "
            + "and r.paymentAttempt.provider in :providers order by r.createdAt asc")
    List<String> findDueForProcessing(@Param("statuses") Collection<RefundStatus> statuses, @Param("now") Instant now,
                                      @Param("providers") Collection<String> providers, Pageable pageable);

    /** Đang PROCESSING quá lâu: có thể app chết giữa lúc gọi cổng. */
    List<Refund> findByStatusAndUpdatedAtBefore(RefundStatus status, Instant before);

    long countByStatus(RefundStatus status);
}
