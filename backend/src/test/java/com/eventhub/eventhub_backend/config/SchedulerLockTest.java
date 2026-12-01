package com.eventhub.eventhub_backend.config;

import com.eventhub.eventhub_backend.booking.service.BookingService;
import com.eventhub.eventhub_backend.common.lock.DistributedLockService;
import com.eventhub.eventhub_backend.event.service.EventService;
import com.eventhub.eventhub_backend.waitlist.repository.WaitlistEntryRepository;
import com.eventhub.eventhub_backend.waitlist.service.WaitlistOfferService;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Scheduler chỉ làm việc khi lấy được khóa; instance khác đang giữ khóa thì bỏ qua lượt này. */
class SchedulerLockTest {

    private final DistributedLockService lockHeldElsewhere = mock(DistributedLockService.class);
    private final DistributedLockService lockFree = mock(DistributedLockService.class);

    SchedulerLockTest() {
        when(lockHeldElsewhere.tryExecuteWithLock(anyString(), any(), any())).thenReturn(false);
        when(lockFree.tryExecuteWithLock(anyString(), any(), any())).thenAnswer(inv -> {
            inv.<Runnable>getArgument(2).run();
            return true;
        });
    }

    @Test
    void bookingExpirySkipsWhenAnotherInstanceHoldsTheLock() {
        BookingService bookings = mock(BookingService.class);
        new BookingScheduler(bookings, lockHeldElsewhere).expirePendingBookings();
        verifyNoInteractions(bookings);

        new BookingScheduler(bookings, lockFree).expirePendingBookings();
        verify(bookings).expirePendingBookings(any());
        verify(lockFree).tryExecuteWithLock(eq("scheduler:booking-expiry"), eq(Duration.ofSeconds(50)), any());
    }

    @Test
    void eventCompletionAndWaitlistSkipWhenLockHeld() {
        EventService events = mock(EventService.class);
        WaitlistOfferService offers = mock(WaitlistOfferService.class);
        WaitlistEntryRepository entries = mock(WaitlistEntryRepository.class);
        com.eventhub.eventhub_backend.waitlist.service.WaitlistService waitlistService =
                mock(com.eventhub.eventhub_backend.waitlist.service.WaitlistService.class);
        com.eventhub.eventhub_backend.ticket.repository.TicketTypeRepository ticketTypes =
                mock(com.eventhub.eventhub_backend.ticket.repository.TicketTypeRepository.class);

        new EventScheduler(events, lockHeldElsewhere).completeExpiredEvents();
        new WaitlistScheduler(offers, entries, lockHeldElsewhere, waitlistService, ticketTypes).expireCreatedWaitlistOffers();
        verifyNoInteractions(events, offers, entries);

        new EventScheduler(events, lockFree).completeExpiredEvents();
        new WaitlistScheduler(offers, entries, lockFree, waitlistService, ticketTypes).expireCreatedWaitlistOffers();
        verify(events).completeExpiredEvents();
        verify(offers).expireCreatedOffers(any());
    }
}
