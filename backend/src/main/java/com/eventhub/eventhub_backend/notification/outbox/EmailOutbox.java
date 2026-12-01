package com.eventhub.eventhub_backend.notification.outbox;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/** Ghi email vào outbox trong transaction hiện tại (không có transaction thì tự mở một transaction ngắn). */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmailOutbox {

    private final OutboxRepository repository;

    @Transactional(propagation = Propagation.REQUIRED)
    public void enqueue(String kind, String recipient, String subject, String html) {
        enqueue(kind, recipient, subject, html, null);
    }

    /** Có dedupeKey: gọi lại với cùng khóa (ví dụ job chạy lại) thì không tạo email thứ hai. */
    @Transactional(propagation = Propagation.REQUIRED)
    public void enqueue(String kind, String recipient, String subject, String html, String dedupeKey) {
        if (recipient == null || recipient.isBlank()) {
            log.warn("Skip outbox email '{}' without recipient", subject);
            return;
        }
        if (dedupeKey != null && repository.existsByDedupeKey(dedupeKey)) {
            return;
        }
        repository.save(OutboxMessage.builder()
                .kind(kind)
                .recipient(recipient)
                .subject(subject)
                .body(html)
                .status(OutboxStatus.PENDING)
                .attempts(0)
                .nextAttemptAt(Instant.now())
                .dedupeKey(dedupeKey)
                .build());
    }
}
