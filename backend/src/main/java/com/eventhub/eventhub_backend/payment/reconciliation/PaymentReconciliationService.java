package com.eventhub.eventhub_backend.payment.reconciliation;

import com.eventhub.eventhub_backend.payment.entity.PaymentAttempt;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttemptStatus;
import com.eventhub.eventhub_backend.payment.gateway.GatewayQueryResult;
import com.eventhub.eventhub_backend.payment.gateway.PaymentGateway;
import com.eventhub.eventhub_backend.payment.gateway.PaymentGateways;
import com.eventhub.eventhub_backend.payment.repository.PaymentAttemptRepository;
import com.eventhub.eventhub_backend.payment.service.settlement.PaymentSettlementService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Đối soát chủ động: hỏi cổng (querydr) về những lần thanh toán chưa có kết quả, phòng khi IPN không bao giờ tới.
 * Kết quả đi qua đúng {@link PaymentSettlementService} như IPN, nên chạy song song với IPN vẫn chỉ phát vé một lần.
 *
 * <p>Gọi cổng nằm ngoài transaction: không giữ khóa DB trong lúc chờ mạng.
 */
@Slf4j
@Service
public class PaymentReconciliationService {

    static final List<PaymentAttemptStatus> OPEN = List.of(PaymentAttemptStatus.PENDING, PaymentAttemptStatus.EXPIRED);

    private final PaymentAttemptRepository attemptRepository;
    private final PaymentSettlementService settlementService;
    private final PaymentGateways gateways;
    private final TransactionTemplate tx;

    /** Chờ IPN chừng này rồi mới hỏi cổng. */
    @Value("${eventhub.reconciliation.min-age:PT5M}")
    Duration minAge = Duration.ofMinutes(5);

    /** Hỏi lại cùng một attempt không sớm hơn khoảng này. */
    @Value("${eventhub.reconciliation.recheck-interval:PT10M}")
    Duration recheckInterval = Duration.ofMinutes(10);

    /** Không hỏi attempt cũ hơn mốc này (VNPay chỉ tra được giao dịch gần đây). */
    @Value("${eventhub.reconciliation.max-age:P7D}")
    Duration maxAge = Duration.ofDays(7);

    @Value("${eventhub.reconciliation.max-checks:12}")
    int maxChecks = 12;

    @Value("${eventhub.reconciliation.batch-size:50}")
    int batchSize = 50;

    public PaymentReconciliationService(PaymentAttemptRepository attemptRepository,
                                        PaymentSettlementService settlementService,
                                        PaymentGateways gateways,
                                        PlatformTransactionManager transactionManager) {
        this.attemptRepository = attemptRepository;
        this.settlementService = settlementService;
        this.gateways = gateways;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public ReconciliationRunResult reconcile(Instant now) {
        if (gateways.providers().isEmpty()) {
            return new ReconciliationRunResult(0, 0, 0, 0, 0, 0);
        }
        List<String> ids = attemptRepository.findReconciliationCandidates(gateways.providers(), OPEN,
                now.minus(minAge), now.minus(maxAge), now.minus(recheckInterval), maxChecks, PageRequest.of(0, batchSize));
        int confirmed = 0, failed = 0, pending = 0, errors = 0, mismatches = 0;
        for (String id : ids) {
            try {
                switch (reconcileOne(id, now)) {
                    case CONFIRMED -> confirmed++;
                    case FAILED -> failed++;
                    case PENDING -> pending++;
                    case MISMATCH -> mismatches++;
                    case ERROR -> errors++;
                }
            } catch (Exception e) {
                errors++;
                log.error("Reconciliation of payment attempt {} failed", id, e);
            }
        }
        if (!ids.isEmpty()) {
            log.info("Reconciliation: checked={} confirmed={} failed={} pending={} errors={} mismatches={}",
                    ids.size(), confirmed, failed, pending, errors, mismatches);
        }
        return new ReconciliationRunResult(ids.size(), confirmed, failed, pending, errors, mismatches);
    }

    private Outcome reconcileOne(String id, Instant now) {
        Optional<PaymentAttempt> found = attemptRepository.findById(id);
        if (found.isEmpty() || !OPEN.contains(found.get().getStatus())) {
            return Outcome.PENDING;
        }
        PaymentAttempt attempt = found.get();
        PaymentGateway gateway = gateways.find(attempt.getProvider()).orElse(null);
        if (gateway == null) {
            return Outcome.PENDING;
        }
        GatewayQueryResult result = gateway.query(attempt);
        String txnRef = attempt.getTxnRef();

        Outcome outcome;
        String note = null;
        switch (result.status()) {
            case PAID -> {
                if (result.amount() != null && result.amount().compareTo(attempt.getAmount()) != 0) {
                    // Không tự xác nhận khi lệch tiền: để admin xem.
                    note = "Cổng báo đã trả " + result.amount() + " nhưng attempt là " + attempt.getAmount();
                    outcome = Outcome.MISMATCH;
                } else {
                    settlementService.settleSuccess(txnRef, attempt.getProvider(), result.transactionNo(), result.responseCode(),
                            "reconciliation:" + result.raw(), result.paidAt() == null ? now : result.paidAt());
                    outcome = Outcome.CONFIRMED;
                }
            }
            case FAILED -> {
                settlementService.recordFailure(txnRef, result.responseCode(), "reconciliation:" + result.raw());
                outcome = Outcome.FAILED;
            }
            case PENDING, NOT_FOUND -> {
                if (result.message() != null && result.message().contains("gian lận")) {
                    note = result.message();
                }
                outcome = Outcome.PENDING;
            }
            default -> {
                note = result.message();
                outcome = Outcome.ERROR;
            }
        }
        String finalNote = note;
        tx.executeWithoutResult(status -> attemptRepository.recordCheck(id, now, finalNote));
        return outcome;
    }

    private enum Outcome {
        CONFIRMED, FAILED, PENDING, MISMATCH, ERROR
    }
}
