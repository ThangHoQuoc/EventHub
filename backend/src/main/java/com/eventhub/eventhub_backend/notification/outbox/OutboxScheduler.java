package com.eventhub.eventhub_backend.notification.outbox;

import com.eventhub.eventhub_backend.common.lock.DistributedLockService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/** Gửi email trong outbox mỗi 15 giây. Tắt bằng eventhub.jobs.enabled=false (test). */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "eventhub.jobs.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxScheduler {

    private final OutboxDispatcher dispatcher;
    private final DistributedLockService lockService;

    @Scheduled(fixedDelayString = "${eventhub.outbox.poll-interval-ms:15000}")
    public void dispatch() {
        lockService.tryExecuteWithLock("scheduler:outbox", Duration.ofSeconds(60), () -> dispatcher.dispatchDue(Instant.now()));
    }
}
