package com.eventhub.eventhub_backend.refund.service;

import com.eventhub.eventhub_backend.common.lock.DistributedLockService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/** Gọi cổng hoàn tiền mỗi phút. Tắt bằng eventhub.jobs.enabled=false. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "eventhub.jobs.enabled", havingValue = "true", matchIfMissing = true)
public class RefundScheduler {

    private final RefundProcessor processor;
    private final DistributedLockService lockService;

    @Scheduled(fixedDelayString = "${eventhub.refund.poll-interval-ms:60000}", initialDelayString = "${eventhub.refund.initial-delay-ms:30000}")
    public void run() {
        lockService.tryExecuteWithLock("scheduler:refunds", Duration.ofMinutes(5), () -> {
            Instant now = Instant.now();
            processor.failStuck(now);
            processor.processDue(now);
        });
    }
}
