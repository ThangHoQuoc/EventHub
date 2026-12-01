package com.eventhub.eventhub_backend.config;

import com.eventhub.eventhub_backend.common.lock.DistributedLockService;
import com.eventhub.eventhub_backend.event.service.EventService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
@RequiredArgsConstructor
public class EventScheduler {

    private final EventService eventService;
    private final DistributedLockService lockService;

    @Scheduled(fixedRate = 60000)
    public void completeExpiredEvents() {
        lockService.tryExecuteWithLock("scheduler:event-completion", Duration.ofSeconds(50),
                eventService::completeExpiredEvents);
    }
}