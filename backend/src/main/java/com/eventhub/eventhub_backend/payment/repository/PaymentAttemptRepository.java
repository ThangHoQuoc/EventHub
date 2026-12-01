package com.eventhub.eventhub_backend.payment.repository;

import com.eventhub.eventhub_backend.payment.entity.PaymentAttempt;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttemptStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PaymentAttemptRepository extends JpaRepository<PaymentAttempt, String> {

    Optional<PaymentAttempt> findByTxnRef(String txnRef);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from PaymentAttempt a where a.txnRef = :txnRef")
    Optional<PaymentAttempt> findByTxnRefForUpdate(@Param("txnRef") String txnRef);

    List<PaymentAttempt> findByBookingIdOrderByCreatedAtAsc(String bookingId);

    /** Scheduler hết hạn booking gọi: đánh dấu các link chưa có kết quả là EXPIRED. */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("update PaymentAttempt a set a.status = :expired, a.updatedAt = CURRENT_TIMESTAMP "
            + "where a.booking.id in :bookingIds and a.status = :pending")
    int markPendingAttempts(@Param("bookingIds") Collection<String> bookingIds,
                            @Param("pending") PaymentAttemptStatus pending,
                            @Param("expired") PaymentAttemptStatus expired);

    /**
     * Attempt cần đối soát: chưa có kết quả cuối (PENDING, hoặc EXPIRED mà chưa từng nghe cổng báo),
     * đủ cũ để IPN lẽ ra đã tới, chưa quá hạn hỏi, và lần hỏi trước đã đủ lâu.
     */
    @Query("select a.id from PaymentAttempt a where a.provider in :providers and a.status in :statuses "
            + "and a.createdAt <= :createdBefore and a.createdAt >= :createdAfter and a.checkCount < :maxChecks "
            + "and (a.lastCheckedAt is null or a.lastCheckedAt <= :checkedBefore) order by a.createdAt asc")
    List<String> findReconciliationCandidates(@Param("providers") Collection<String> providers,
                                              @Param("statuses") Collection<PaymentAttemptStatus> statuses,
                                              @Param("createdBefore") java.time.Instant createdBefore,
                                              @Param("createdAfter") java.time.Instant createdAfter,
                                              @Param("checkedBefore") java.time.Instant checkedBefore,
                                              @Param("maxChecks") int maxChecks,
                                              org.springframework.data.domain.Pageable pageable);

    /** Ghi lại một lần hỏi cổng. Chỉ khóa dòng attempt, không khóa booking, nên không lệch thứ tự khóa. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update PaymentAttempt a set a.lastCheckedAt = :at, a.checkCount = a.checkCount + 1, "
            + "a.reconcileNote = coalesce(:note, a.reconcileNote), a.updatedAt = CURRENT_TIMESTAMP where a.id = :id")
    int recordCheck(@Param("id") String id, @Param("at") java.time.Instant at, @Param("note") String note);

    /** Attempt còn treo sau khi đã hết lượt hỏi cổng: cần người xem. */
    @Query("select a from PaymentAttempt a where a.status in :statuses and a.checkCount >= :maxChecks order by a.createdAt desc")
    List<PaymentAttempt> findUnresolved(@Param("statuses") Collection<PaymentAttemptStatus> statuses,
                                        @Param("maxChecks") int maxChecks,
                                        org.springframework.data.domain.Pageable pageable);

    @Query("select a from PaymentAttempt a where a.reconcileNote is not null order by a.updatedAt desc")
    List<PaymentAttempt> findWithReconcileNote(org.springframework.data.domain.Pageable pageable);

    long countByStatus(PaymentAttemptStatus status);

    /** Tiền đã về (attempt thành công) nhưng đơn không ở trạng thái đã xác nhận/đã hoàn: lệch cần xem. */
    @Query("select a from PaymentAttempt a where a.status in :paid and a.booking.status not in :okBookingStatuses order by a.createdAt desc")
    List<PaymentAttempt> findPaidWithUnexpectedBooking(@Param("paid") Collection<PaymentAttemptStatus> paid,
                                                       @Param("okBookingStatuses") Collection<com.eventhub.eventhub_backend.booking.entity.BookingStatus> okBookingStatuses,
                                                       org.springframework.data.domain.Pageable pageable);

    /** Attempt thành công gần nhất của đơn; dùng để hoàn tiền qua cổng. */
    @Query("select a from PaymentAttempt a where a.booking.id = :bookingId and a.status in :paid order by a.completedAt desc, a.createdAt desc")
    List<PaymentAttempt> findPaidByBooking(@Param("bookingId") String bookingId,
                                           @Param("paid") Collection<PaymentAttemptStatus> paid);
}
