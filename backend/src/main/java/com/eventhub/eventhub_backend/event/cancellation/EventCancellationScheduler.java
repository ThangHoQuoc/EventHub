package com.eventhub.eventhub_backend.event.cancellation;

import com.eventhub.eventhub_backend.common.lock.DistributedLockService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** Chạy tiếp các yêu cầu hủy đã duyệt mà chưa xong (app chết giữa chừng, hoặc có đơn lỗi). */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "eventhub.jobs.enabled", havingValue = "true", matchIfMissing = true)
public class EventCancellationScheduler {

    private final EventCancellationRepository repository;
    private final EventCancellationProcessor processor;
    private final DistributedLockService lockService;

    @Scheduled(fixedDelayString = "${eventhub.cancellation.poll-interval-ms:300000}", initialDelayString = "${eventhub.cancellation.initial-delay-ms:90000}")
    public void run() {
        lockService.tryExecuteWithLock("scheduler:event-cancellation", Duration.ofMinutes(10), () ->
                repository.findIdsByStatus(EventCancellationStatus.APPROVED).forEach(id -> {
                    try {
                        processor.process(id);
                    } catch (Exception e) {
                        log.error("Event cancellation {} failed", id, e);
                    }
                }));
    }
}
