package com.eventhub.eventhub_backend.cache;

import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.event.entity.EventStatus;
import com.eventhub.eventhub_backend.event.repository.EventRepository;
import com.eventhub.eventhub_backend.user.entity.Role;
import com.eventhub.eventhub_backend.user.entity.Status;
import com.eventhub.eventhub_backend.user.entity.User;
import com.eventhub.eventhub_backend.user.repository.UserRepository;

import java.time.Instant;
import java.util.UUID;

final class EventCacheTestSupport {

    private EventCacheTestSupport() {
    }

    static Event publishedEvent(UserRepository users, EventRepository events) {
        User organizer = users.save(User.builder().email(UUID.randomUUID() + "@example.test")
                .password("test-only-hash").fullName("Cache fixture")
                .role(Role.ORGANIZER).status(Status.ACTIVE).build());
        return events.save(Event.builder().title("Cache event").description("Mô tả").location("HCM")
                .startAt(Instant.now().plusSeconds(3600)).endAt(Instant.now().plusSeconds(7200))
                .status(EventStatus.PUBLISHED).organizer(organizer).build());
    }
}
