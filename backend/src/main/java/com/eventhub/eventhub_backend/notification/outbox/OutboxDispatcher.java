package com.eventhub.eventhub_backend.notification.outbox;

import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Gửi email trong outbox. Mỗi email một transaction, khóa dòng trước khi gửi: hai instance cùng chạy
 * không gửi trùng. Lỗi thì thử lại với thời gian chờ tăng dần (1, 2, 4, ... phút), hết lượt thì FAILED.
 */
@Slf4j
@Service
public class OutboxDispatcher {

    private final OutboxRepository repository;
    private final JavaMailSender mailSender;
    private final TransactionTemplate tx;
    private final boolean mailEnabled;
    private final String fromAddress;
    private final int maxAttempts;
    private final int batchSize;

    public OutboxDispatcher(OutboxRepository repository,
                            JavaMailSender mailSender,
                            PlatformTransactionManager transactionManager,
                            @Value("${app.mail.enabled:false}") boolean mailEnabled,
                            @Value("${app.mail.from-address:no-reply@eventhub.vn}") String fromAddress,
                            @Value("${eventhub.outbox.max-attempts:8}") int maxAttempts,
                            @Value("${eventhub.outbox.batch-size:50}") int batchSize) {
        this.repository = repository;
        this.mailSender = mailSender;
        this.tx = new TransactionTemplate(transactionManager);
        this.mailEnabled = mailEnabled;
        this.fromAddress = fromAddress;
        this.maxAttempts = maxAttempts;
        this.batchSize = batchSize;
    }

    /** Gửi các email đến hạn; trả về số email gửi thành công. */
    public int dispatchDue(Instant now) {
        List<String> ids = repository.findDueIds(OutboxStatus.PENDING, now, PageRequest.of(0, batchSize));
        int sent = 0;
        for (String id : ids) {
            Boolean ok = tx.execute(status -> dispatchOne(id, now));
            if (Boolean.TRUE.equals(ok)) {
                sent++;
            }
        }
        return sent;
    }

    private boolean dispatchOne(String id, Instant now) {
        OutboxMessage message = repository.findByIdForUpdate(id).orElse(null);
        if (message == null || message.getStatus() != OutboxStatus.PENDING || message.getNextAttemptAt().isAfter(now)) {
            return false; // instance khác vừa gửi xong
        }
        try {
            send(message);
            message.setAttempts(message.getAttempts() + 1);
            message.setStatus(OutboxStatus.SENT);
            message.setSentAt(Instant.now());
            message.setLastError(null);
            repository.save(message);
            return true;
        } catch (Exception e) {
            int attempts = message.getAttempts() + 1;
            message.setAttempts(attempts);
            message.setLastError(e.getClass().getSimpleName() + ": " + e.getMessage());
            if (attempts >= maxAttempts) {
                message.setStatus(OutboxStatus.FAILED);
                log.error("Outbox email {} to {} failed {} times; giving up", id, message.getRecipient(), attempts);
            } else {
                message.setNextAttemptAt(now.plus(Duration.ofMinutes(1L << Math.min(attempts - 1, 10))));
                log.warn("Outbox email {} to {} failed (attempt {}): {}", id, message.getRecipient(), attempts, e.getMessage());
            }
            repository.save(message);
            return false;
        }
    }

    private void send(OutboxMessage message) throws Exception {
        if (!mailEnabled) {
            log.info("[MOCK EMAIL] To: {} | Subject: {}", message.getRecipient(), message.getSubject());
            return;
        }
        MimeMessage mime = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(mime, true, "UTF-8");
        helper.setFrom(fromAddress, "EventHub Ticketing");
        helper.setTo(message.getRecipient());
        helper.setSubject(message.getSubject());
        helper.setText(message.getBody(), true);
        mailSender.send(mime);
    }
}
