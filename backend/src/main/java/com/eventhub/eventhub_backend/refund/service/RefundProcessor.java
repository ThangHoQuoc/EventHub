package com.eventhub.eventhub_backend.refund.service;

import com.eventhub.eventhub_backend.payment.entity.PaymentAttempt;
import com.eventhub.eventhub_backend.payment.gateway.GatewayRefundResult;
import com.eventhub.eventhub_backend.payment.gateway.PaymentGateway;
import com.eventhub.eventhub_backend.payment.gateway.PaymentGateways;
import com.eventhub.eventhub_backend.refund.entity.Refund;
import com.eventhub.eventhub_backend.refund.entity.RefundStatus;
import com.eventhub.eventhub_backend.refund.repository.RefundRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Gọi cổng hoàn tiền cho các Refund đã APPROVED.
 *
 * <p>Mỗi refund đi qua ba bước: (1) transaction ngắn chuyển APPROVED → PROCESSING; (2) gọi cổng, ngoài transaction;
 * (3) transaction ngắn ghi kết quả. Lỗi tạm thời thì về lại APPROVED với backoff 1, 2, 4… phút; hết lượt thì FAILED
 * để admin xử lý. Nếu app chết giữa (1) và (3), refund kẹt ở PROCESSING; {@link #failStuck} chuyển nó sang FAILED
 * thay vì tự gọi lại, vì không biết cổng đã hoàn hay chưa (tránh hoàn hai lần).
 */
@Slf4j
@Service
public class RefundProcessor {

    private final RefundRepository refundRepository;
    private final PaymentGateways gateways;
    private final TransactionTemplate tx;

    @Value("${eventhub.refund.max-attempts:5}")
    int maxAttempts = 5;

    @Value("${eventhub.refund.batch-size:20}")
    int batchSize = 20;

    @Value("${eventhub.refund.stuck-after:PT30M}")
    Duration stuckAfter = Duration.ofMinutes(30);

    public RefundProcessor(RefundRepository refundRepository, PaymentGateways gateways,
                           PlatformTransactionManager transactionManager) {
        this.refundRepository = refundRepository;
        this.gateways = gateways;
        this.tx = new TransactionTemplate(transactionManager);
    }

    /** @return số refund đã gọi cổng trong lượt này */
    public int processDue(Instant now) {
        if (gateways.providers().isEmpty()) {
            return 0;
        }
        List<String> ids = refundRepository.findDueForProcessing(List.of(RefundStatus.APPROVED), now, gateways.providers(),
                PageRequest.of(0, batchSize));
        int processed = 0;
        for (String id : ids) {
            try {
                if (processOne(id, now)) {
                    processed++;
                }
            } catch (Exception e) {
                log.error("Refund {} processing failed", id, e);
            }
        }
        return processed;
    }

    private boolean processOne(String id, Instant now) {
        Claim claim = tx.execute(status -> {
            Refund refund = refundRepository.findByIdForUpdate(id).orElse(null);
            if (refund == null || refund.getStatus() != RefundStatus.APPROVED
                    || (refund.getNextAttemptAt() != null && refund.getNextAttemptAt().isAfter(now))) {
                return null;
            }
            PaymentAttempt attempt = refund.getPaymentAttempt();
            PaymentGateway gateway = attempt == null ? null : gateways.find(attempt.getProvider()).orElse(null);
            if (gateway == null) {
                return null;
            }
            refund.transitionTo(RefundStatus.PROCESSING);
            refund.setAttempts(refund.getAttempts() + 1);
            refundRepository.save(refund);
            // Ép tải các trường cần dùng ngoài transaction.
            attempt.getTxnRef();
            return new Claim(gateway, attempt, refund.getAmount(), requestId(refund), refund.getAttempts());
        });
        if (claim == null) {
            return false;
        }

        GatewayRefundResult result;
        try {
            result = claim.gateway().refund(claim.attempt(), claim.amount(), claim.requestId(), "eventhub");
        } catch (Exception e) {
            result = GatewayRefundResult.error(e.getMessage());
        }
        GatewayRefundResult finalResult = result;
        tx.executeWithoutResult(status -> record(id, finalResult, now));
        return true;
    }

    private void record(String id, GatewayRefundResult result, Instant now) {
        Refund refund = refundRepository.findByIdForUpdate(id).orElseThrow();
        if (refund.getStatus() != RefundStatus.PROCESSING) {
            // Admin đã đánh dấu xong bằng tay trong lúc chờ cổng: giữ quyết định của admin.
            return;
        }
        switch (result.status()) {
            case SUCCEEDED -> {
                refund.transitionTo(RefundStatus.SUCCEEDED);
                refund.setProviderRef(result.providerRef());
                refund.setCompletedAt(now);
                refund.setNextAttemptAt(null);
                refund.setLastError(null);
            }
            case REJECTED -> {
                refund.transitionTo(RefundStatus.FAILED);
                refund.setLastError(result.message());
                refund.setNextAttemptAt(null);
            }
            case ERROR -> {
                refund.transitionTo(RefundStatus.FAILED);
                refund.setLastError(result.message());
                if (refund.getAttempts() < maxAttempts) {
                    refund.transitionTo(RefundStatus.APPROVED);
                    refund.setNextAttemptAt(now.plus(Duration.ofMinutes(1L << Math.min(refund.getAttempts() - 1, 10))));
                } else {
                    refund.setNextAttemptAt(null);
                }
            }
        }
        refundRepository.save(refund);
        log.info("Refund {} -> {} ({})", id, refund.getStatus(), result.message());
    }

    /** Refund kẹt PROCESSING quá lâu → FAILED kèm ghi chú, để admin kiểm tra trên cổng trước khi thử lại. */
    public int failStuck(Instant now) {
        List<Refund> stuck = refundRepository.findByStatusAndUpdatedAtBefore(RefundStatus.PROCESSING, now.minus(stuckAfter));
        int count = 0;
        for (Refund candidate : stuck) {
            Boolean changed = tx.execute(status -> {
                Refund refund = refundRepository.findByIdForUpdate(candidate.getId()).orElse(null);
                if (refund == null || refund.getStatus() != RefundStatus.PROCESSING) {
                    return false;
                }
                refund.transitionTo(RefundStatus.FAILED);
                refund.setLastError("Kẹt ở PROCESSING quá " + stuckAfter.toMinutes()
                        + " phút; kiểm tra trên trang merchant trước khi thử lại để tránh hoàn hai lần");
                refund.setNextAttemptAt(null);
                refundRepository.save(refund);
                return true;
            });
            if (Boolean.TRUE.equals(changed)) {
                count++;
            }
        }
        return count;
    }

    /** VNPay yêu cầu RequestId ≤ 32 ký tự và không trùng trong ngày: id refund + số lần thử. */
    private static String requestId(Refund refund) {
        String base = refund.getId().replace("-", "");
        return base.substring(0, Math.min(base.length(), 28)) + String.format("%04d", refund.getAttempts() % 10_000);
    }

    private record Claim(PaymentGateway gateway, PaymentAttempt attempt, BigDecimal amount, String requestId, int attempts) {
    }
}
