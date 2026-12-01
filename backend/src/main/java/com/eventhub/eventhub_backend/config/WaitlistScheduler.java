package com.eventhub.eventhub_backend.config;

import com.eventhub.eventhub_backend.common.lock.DistributedLockService;
import com.eventhub.eventhub_backend.waitlist.service.WaitlistOfferService;
import com.eventhub.eventhub_backend.waitlist.entity.WaitlistEntryStatus;
import com.eventhub.eventhub_backend.waitlist.repository.WaitlistEntryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

@Component
@RequiredArgsConstructor
@Slf4j
public class WaitlistScheduler {

    private final WaitlistOfferService waitlistOfferService;
    private final WaitlistEntryRepository waitlistEntryRepository;
    private final DistributedLockService lockService;
    private final com.eventhub.eventhub_backend.waitlist.service.WaitlistService waitlistService;
    private final com.eventhub.eventhub_backend.ticket.repository.TicketTypeRepository ticketTypeRepository;

    @Scheduled(fixedRate = 60000)
    public void expireCreatedWaitlistOffers() {
        lockService.tryExecuteWithLock("scheduler:waitlist", Duration.ofSeconds(50), this::runOnce);
    }

    private void runOnce() {
        waitlistOfferService.expireCreatedOffers(Instant.now());
        // Hết cửa sổ bán thì đóng hàng chờ: không còn bán, giữ người ta chờ là vô ích.
        for (String typeId : ticketTypeRepository.findSaleEndedWithWaitlist(
                java.util.List.of(WaitlistEntryStatus.WAITING, WaitlistEntryStatus.OFFERED), Instant.now())) {
            try {
                waitlistService.closeWaitlistForTicketType(typeId);
            } catch (RuntimeException failure) {
                log.warn("Closing waitlist for ticket type {} failed; will retry next run", typeId, failure);
            }
        }
        for (String typeId : waitlistEntryRepository.findWaitingTicketTypeIds(WaitlistEntryStatus.WAITING)) {
            try {
                waitlistOfferService.offerAvailableEntries(typeId);
            } catch (RuntimeException failure) {
                log.warn("Waitlist reconciliation failed for ticket type {}; will retry next run", typeId, failure);
            }
        }
    }
}
