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
}
