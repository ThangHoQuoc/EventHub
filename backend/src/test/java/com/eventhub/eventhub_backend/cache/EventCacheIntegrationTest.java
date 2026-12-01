package com.eventhub.eventhub_backend.cache;

import com.eventhub.eventhub_backend.common.exception.AppException;
import com.eventhub.eventhub_backend.config.BookingScheduler;
import com.eventhub.eventhub_backend.config.CacheConfig;
import com.eventhub.eventhub_backend.config.EventScheduler;
import com.eventhub.eventhub_backend.config.WaitlistScheduler;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.event.repository.EventRepository;
import com.eventhub.eventhub_backend.event.service.EventService;
import com.eventhub.eventhub_backend.user.entity.Role;
import com.eventhub.eventhub_backend.user.repository.UserRepository;
import com.eventhub.eventhub_backend.user.service.CurrentUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/** Cache chi tiết sự kiện public (bản in-memory, Redis tắt): đọc lần 2 không chạm DB, hủy sự kiện thì xóa cache. */
@SpringBootTest
class EventCacheIntegrationTest {

    @Autowired EventService eventService;
    @Autowired UserRepository userRepository;
    @Autowired CacheManager cacheManager;
    @MockitoSpyBean EventRepository eventRepository;
    @MockitoBean CurrentUserService currentUserService;
    // Tắt scheduler: EventScheduler chạy ngay khi context khởi động và xóa toàn bộ cache,
    // nếu rơi vào giữa hai lần đọc thì lần đọc thứ hai lại chạm DB.
    @MockitoBean BookingScheduler bookingScheduler;
    @MockitoBean EventScheduler eventScheduler;
    @MockitoBean WaitlistScheduler waitlistScheduler;

    @BeforeEach
    void clearCache() {
        cacheManager.getCache(CacheConfig.PUBLIC_EVENT_DETAIL).clear();
    }

    @Test
    void secondReadIsServedFromCacheAndCancelEvictsIt() {
        Event event = EventCacheTestSupport.publishedEvent(userRepository, eventRepository);
        clearInvocations(eventRepository);

        assertThat(eventService.getPublishedEvent(event.getId()).getTitle()).isEqualTo("Cache event");
        assertThat(eventService.getPublishedEvent(event.getId()).getTitle()).isEqualTo("Cache event");
        verify(eventRepository, times(1)).findById(event.getId());

        when(currentUserService.getCurrentUserRole()).thenReturn(Role.ADMIN);
        eventService.cancelEvent(event.getId());

        // Nếu cache không bị xóa, lần đọc này vẫn trả sự kiện PUBLISHED cũ.
        assertThatThrownBy(() -> eventService.getPublishedEvent(event.getId())).isInstanceOf(AppException.class);
    }
}
