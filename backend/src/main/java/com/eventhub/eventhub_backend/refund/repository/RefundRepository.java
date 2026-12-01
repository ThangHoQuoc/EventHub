package com.eventhub.eventhub_backend.refund.repository;

import com.eventhub.eventhub_backend.refund.entity.Refund;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RefundRepository extends JpaRepository<Refund, String> {

    Optional<Refund> findByPaymentAttemptId(String paymentAttemptId);

    List<Refund> findByBookingIdOrderByCreatedAtAsc(String bookingId);
}
