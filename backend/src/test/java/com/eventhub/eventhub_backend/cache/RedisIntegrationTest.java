package com.eventhub.eventhub_backend.cache;

import com.eventhub.eventhub_backend.common.lock.DistributedLockService;
import com.eventhub.eventhub_backend.common.lock.RedissonDistributedLockService;
import com.eventhub.eventhub_backend.config.BookingScheduler;
import com.eventhub.eventhub_backend.config.EventScheduler;
import com.eventhub.eventhub_backend.config.WaitlistScheduler;
import com.eventhub.eventhub_backend.event.dto.response.EventResponse;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.event.entity.EventStatus;
import com.eventhub.eventhub_backend.event.repository.EventRepository;
import com.eventhub.eventhub_backend.event.service.EventService;
import com.eventhub.eventhub_backend.support.RedisTestServer;
import com.eventhub.eventhub_backend.user.entity.Role;
import com.eventhub.eventhub_backend.user.repository.UserRepository;
import com.eventhub.eventhub_backend.user.service.CurrentUserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/** Bật eventhub.redis.enabled: app dùng Redisson cho khóa và Redis cho cache chi tiết sự kiện. */
@SpringBootTest(properties = "eventhub.redis.enabled=true")
@ExtendWith(RedisTestServer.Condition.class)
class RedisIntegrationTest {

    @DynamicPropertySource
    static void redis(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", () -> RedisTestServer.get().host());
        registry.add("spring.data.redis.port", () -> RedisTestServer.get().port());
    }

    @Autowired EventService eventService;
    @Autowired EventRepository eventRepository;
    @Autowired UserRepository userRepository;
    @Autowired StringRedisTemplate redis;
    @Autowired DistributedLockService lockService;
    @MockitoBean CurrentUserService currentUserService;
    @MockitoBean BookingScheduler bookingScheduler;
    @MockitoBean EventScheduler eventScheduler;
    @MockitoBean WaitlistScheduler waitlistScheduler;

    @Test
    void usesRedissonLock() {
        assertThat(lockService).isInstanceOf(RedissonDistributedLockService.class);
    }

    @Test
    void publicEventDetailIsStoredInRedisAndEvictedOnCancel() {
        Event event = EventCacheTestSupport.publishedEvent(userRepository, eventRepository);
        String key = "eventhub:cache:publicEventDetail::" + event.getId();

        EventResponse first = eventService.getPublishedEvent(event.getId());
        assertThat(redis.hasKey(key)).isTrue();
        assertThat(redis.getExpire(key)).isPositive();

        // Đọc lại từ Redis: JSON phải dựng lại được EventResponse (kể cả Instant).
        EventResponse cached = eventService.getPublishedEvent(event.getId());
        assertThat(cached.getStartAt()).isEqualTo(first.getStartAt());
        assertThat(cached.getStatus()).isEqualTo(EventStatus.PUBLISHED);

        when(currentUserService.getCurrentUserRole()).thenReturn(Role.ADMIN);
        eventService.cancelEvent(event.getId());
        assertThat(redis.hasKey(key)).isFalse();
    }
}
