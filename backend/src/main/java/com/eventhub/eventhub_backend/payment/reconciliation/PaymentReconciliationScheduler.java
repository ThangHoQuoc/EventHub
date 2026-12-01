package com.eventhub.eventhub_backend.payment.reconciliation;

import com.eventhub.eventhub_backend.common.lock.DistributedLockService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/** Đối soát thanh toán treo mỗi 5 phút. Tắt bằng eventhub.jobs.enabled=false. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "eventhub.jobs.enabled", havingValue = "true", matchIfMissing = true)
public class PaymentReconciliationScheduler {

    private final PaymentReconciliationService reconciliationService;
    private final DistributedLockService lockService;

    @Scheduled(fixedDelayString = "${eventhub.reconciliation.poll-interval-ms:300000}",
            initialDelayString = "${eventhub.reconciliation.initial-delay-ms:60000}")
    public void run() {
        lockService.tryExecuteWithLock("scheduler:payment-reconciliation", Duration.ofMinutes(4),
                () -> reconciliationService.reconcile(Instant.now()));
    }
}
