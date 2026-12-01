package com.eventhub.eventhub_backend.notification;

import com.eventhub.eventhub_backend.notification.outbox.OutboxDispatcher;
import com.eventhub.eventhub_backend.notification.outbox.OutboxMessage;
import com.eventhub.eventhub_backend.notification.outbox.OutboxRepository;
import com.eventhub.eventhub_backend.notification.outbox.OutboxStatus;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class OutboxDispatcherTest {

    private final OutboxRepository repository = mock(OutboxRepository.class);
    private final JavaMailSender mailSender = mock(JavaMailSender.class);
    private final PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
    private final Instant now = Instant.parse("2026-12-01T10:00:00Z");
    private OutboxDispatcher dispatcher;
    private OutboxMessage message;

    @BeforeEach
    void setUp() {
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage(Session.getInstance(new Properties())));
        dispatcher = new OutboxDispatcher(repository, mailSender, txManager, true, "no-reply@eventhub.vn", 3, 50);
        message = OutboxMessage.builder().kind("TEST").recipient("a@example.test").subject("S").body("<p>x</p>")
                .status(OutboxStatus.PENDING).attempts(0).nextAttemptAt(now).build();
        message.setId("m1");
        when(repository.findDueIds(any(), any(), any())).thenReturn(List.of("m1"));
        when(repository.findByIdForUpdate("m1")).thenReturn(Optional.of(message));
    }

    @Test
    void sendsDueMessageAndMarksItSent() {
        assertThat(dispatcher.dispatchDue(now)).isEqualTo(1);

        verify(mailSender).send(any(MimeMessage.class));
        assertThat(message.getStatus()).isEqualTo(OutboxStatus.SENT);
        assertThat(message.getSentAt()).isNotNull();
    }

    @Test
    void smtpFailureIsRetriedWithBackoffThenGivesUp() {
        doThrow(new MailSendException("smtp down")).when(mailSender).send(any(MimeMessage.class));

        assertThat(dispatcher.dispatchDue(now)).isZero();
        assertThat(message.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(message.getAttempts()).isEqualTo(1);
        assertThat(message.getNextAttemptAt()).isEqualTo(now.plus(Duration.ofMinutes(1)));
        assertThat(message.getLastError()).contains("smtp down");

        message.setNextAttemptAt(now);
        dispatcher.dispatchDue(now);
        assertThat(message.getNextAttemptAt()).isEqualTo(now.plus(Duration.ofMinutes(2)));

        message.setNextAttemptAt(now);
        dispatcher.dispatchDue(now);
        assertThat(message.getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(message.getAttempts()).isEqualTo(3);
    }

    @Test
    void messageAlreadySentByAnotherInstanceIsSkipped() {
        message.setStatus(OutboxStatus.SENT);

        assertThat(dispatcher.dispatchDue(now)).isZero();
        verify(mailSender, never()).send(any(MimeMessage.class));
    }
}
