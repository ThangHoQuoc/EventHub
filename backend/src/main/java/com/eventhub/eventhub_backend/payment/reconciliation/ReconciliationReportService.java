package com.eventhub.eventhub_backend.payment.reconciliation;

import com.eventhub.eventhub_backend.booking.entity.BookingStatus;
import com.eventhub.eventhub_backend.booking.repository.BookingRepository;
import com.eventhub.eventhub_backend.notification.outbox.OutboxRepository;
import com.eventhub.eventhub_backend.notification.outbox.OutboxStatus;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttempt;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttemptStatus;
import com.eventhub.eventhub_backend.payment.repository.PaymentAttemptRepository;
import com.eventhub.eventhub_backend.refund.entity.RefundStatus;
import com.eventhub.eventhub_backend.refund.repository.RefundRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ReconciliationReportService {

    private static final int ROWS = 100;

    private final PaymentAttemptRepository attemptRepository;
    private final BookingRepository bookingRepository;
    private final RefundRepository refundRepository;
    private final OutboxRepository outboxRepository;

    @Value("${eventhub.reconciliation.max-checks:12}")
    int maxChecks = 12;

    @Transactional(readOnly = true)
    public ReconciliationReport build() {
        Map<String, Long> attempts = new LinkedHashMap<>();
        for (PaymentAttemptStatus s : PaymentAttemptStatus.values()) {
            attempts.put(s.name(), attemptRepository.countByStatus(s));
        }
        Map<String, Long> refunds = new LinkedHashMap<>();
        for (RefundStatus s : RefundStatus.values()) {
            refunds.put(s.name(), refundRepository.countByStatus(s));
        }
        Map<String, Long> outbox = new LinkedHashMap<>();
        for (OutboxStatus s : OutboxStatus.values()) {
            outbox.put(s.name(), outboxRepository.countByStatus(s));
        }
        PageRequest page = PageRequest.of(0, ROWS);
        return ReconciliationReport.builder()
                .generatedAt(Instant.now())
                .attemptsByStatus(attempts)
                .refundsByStatus(refunds)
                .outboxByStatus(outbox)
                .unresolvedAttempts(rows(attemptRepository.findUnresolved(PaymentReconciliationService.OPEN, maxChecks, page)))
                .flaggedAttempts(rows(attemptRepository.findWithReconcileNote(page)))
                .paidWithUnexpectedBooking(rows(attemptRepository.findPaidWithUnexpectedBooking(
                        List.of(PaymentAttemptStatus.SUCCESS, PaymentAttemptStatus.SUCCESS_LATE),
                        List.of(BookingStatus.CONFIRMED, BookingStatus.REFUNDED), page)))
                .confirmedWithoutPayment(bookingRepository.findConfirmedWithoutPayment(page).stream()
                        .map(b -> ReconciliationReport.BookingRow.builder()
                                .bookingId(b.getId())
                                .totalAmount(b.getTotalAmount())
                                .status(b.getStatus())
                                .createdAt(b.getCreatedAt())
                                .build())
                        .toList())
                .build();
    }

    private static List<ReconciliationReport.AttemptRow> rows(List<PaymentAttempt> attempts) {
        return attempts.stream().map(a -> ReconciliationReport.AttemptRow.builder()
                .attemptId(a.getId())
                .bookingId(a.getBooking().getId())
                .txnRef(a.getTxnRef())
                .provider(a.getProvider())
                .amount(a.getAmount())
                .status(a.getStatus())
                .bookingStatus(a.getBooking().getStatus())
                .checkCount(a.getCheckCount())
                .lastCheckedAt(a.getLastCheckedAt())
                .note(a.getReconcileNote())
                .createdAt(a.getCreatedAt())
                .build()).toList();
    }
}
