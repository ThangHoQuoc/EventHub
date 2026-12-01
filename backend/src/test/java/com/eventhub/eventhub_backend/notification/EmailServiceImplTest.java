package com.eventhub.eventhub_backend.notification;

import com.eventhub.eventhub_backend.booking.entity.Booking;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.notification.service.Impl.EmailServiceImpl;
import com.eventhub.eventhub_backend.notification.service.QRCodeService;
import com.eventhub.eventhub_backend.ticket.entity.TicketType;
import com.eventhub.eventhub_backend.ticketing.dto.response.TicketResponse;
import com.eventhub.eventhub_backend.ticketing.entity.Ticket;
import com.eventhub.eventhub_backend.user.entity.User;
import com.eventhub.eventhub_backend.waitlist.entity.WaitlistEntry;
import com.eventhub.eventhub_backend.waitlist.entity.WaitlistOffer;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class EmailServiceImplTest {

    private final JavaMailSender javaMailSender = mock(JavaMailSender.class);
    private final QRCodeService qrCodeService = mock(QRCodeService.class);

    /** Giữ lại task thay vì chạy ngay, để test kiểm soát thời điểm luồng mail chạy. */
    private final List<Runnable> queuedMailTasks = new ArrayList<>();

    private EmailServiceImpl emailService;

    @BeforeEach
    void setUp() {
        emailService = new EmailServiceImpl(javaMailSender, qrCodeService, queuedMailTasks::add);
        ReflectionTestUtils.setField(emailService, "mailEnabled", false);
        ReflectionTestUtils.setField(emailService, "fromAddress", "no-reply@eventhub.vn");
        ReflectionTestUtils.setField(emailService, "frontendUrl", "http://localhost:5173");

        when(qrCodeService.generateQRCodeBase64(any(), anyInt(), anyInt()))
                .thenReturn("data:image/png;base64,mockQrCodeBase64String");

        MimeMessage mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
        when(javaMailSender.createMimeMessage()).thenReturn(mimeMessage);
    }

    @AfterEach
    void clearTransactionSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private void runQueuedMailTasks() {
        List<Runnable> tasks = List.copyOf(queuedMailTasks);
        queuedMailTasks.clear();
        tasks.forEach(Runnable::run);
    }

    private Booking paidBooking(String id) {
        User customer = User.builder().email("buyer@gmail.com").fullName("Nguyen Van A").build();
        Booking booking = Booking.builder().customer(customer).totalAmount(BigDecimal.valueOf(500000)).build();
        booking.setId(id);
        return booking;
    }

    private TicketResponse ticketFor(String bookingId) {
        return TicketResponse.builder()
                .ticketCode("EVH-" + bookingId + "-1")
                .qrPayload("EVENTHUB|TICKET|EVH-" + bookingId + "-1")
                .ticketTypeName("Standard")
                .eventTitle("Music Festival 2026")
                .build();
    }

    @Test
    void sendTicketConfirmationEmail_insideTransaction_waitsForCommit() {
        ReflectionTestUtils.setField(emailService, "mailEnabled", true);
        TransactionSynchronizationManager.initSynchronization();

        emailService.sendTicketConfirmationEmail(paidBooking("booking-tx-1"), List.of(ticketFor("booking-tx-1")));

        assertTrue(queuedMailTasks.isEmpty(), "Chưa commit thì chưa được đẩy việc gửi mail");
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        assertEquals(1, queuedMailTasks.size());
        runQueuedMailTasks();
        verify(javaMailSender, times(1)).send(any(MimeMessage.class));
    }

    @Test
    void sendTicketConfirmationEmail_whenTransactionRollsBack_sendsNothing() {
        ReflectionTestUtils.setField(emailService, "mailEnabled", true);
        TransactionSynchronizationManager.initSynchronization();

        emailService.sendTicketConfirmationEmail(paidBooking("booking-tx-2"), List.of(ticketFor("booking-tx-2")));
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        assertTrue(queuedMailTasks.isEmpty());
        verify(javaMailSender, never()).send(any(MimeMessage.class));
    }

    @Test
    void sendTicketConfirmationEmail_mailThreadDoesNotTouchEntity() {
        ReflectionTestUtils.setField(emailService, "mailEnabled", true);
        Booking booking = paidBooking("booking-snapshot");

        emailService.sendTicketConfirmationEmail(booking, List.of(ticketFor("booking-snapshot")));
        // Mô phỏng entity không còn dùng được (session đã đóng/đổi trạng thái) khi luồng mail chạy.
        booking.setCustomer(null);
        booking.setTotalAmount(null);
        runQueuedMailTasks();

        verify(javaMailSender, times(1)).send(any(MimeMessage.class));
    }

    @Test
    void sendTicketConfirmationEmail_whenMailDisabled_shouldLogMockEmailWithoutThrowing() {
        User customer = User.builder().email("buyer@gmail.com").fullName("Nguyen Van A").build();
        Booking booking = Booking.builder().customer(customer).totalAmount(BigDecimal.valueOf(250000)).build();
        booking.setId("booking-001");

        TicketResponse ticketResponse = TicketResponse.builder()
                .ticketCode("EVH-booking-001-1")
                .qrPayload("EVENTHUB|TICKET|EVH-booking-001-1")
                .ticketTypeName("VIP")
                .eventTitle("Tech Summit 2026")
                .build();

        emailService.sendTicketConfirmationEmail(booking, List.of(ticketResponse));
        runQueuedMailTasks();

        verify(javaMailSender, never()).send(any(MimeMessage.class));
    }

    @Test
    void sendTicketConfirmationEmail_whenMailEnabled_shouldCallMailSender() {
        ReflectionTestUtils.setField(emailService, "mailEnabled", true);

        User customer = User.builder().email("buyer@gmail.com").fullName("Nguyen Van A").build();
        Booking booking = Booking.builder().customer(customer).totalAmount(BigDecimal.valueOf(500000)).build();
        booking.setId("booking-002");

        TicketResponse ticketResponse = TicketResponse.builder()
                .ticketCode("EVH-booking-002-1")
                .qrPayload("EVENTHUB|TICKET|EVH-booking-002-1")
                .ticketTypeName("Standard")
                .eventTitle("Music Festival 2026")
                .build();

        emailService.sendTicketConfirmationEmail(booking, List.of(ticketResponse));
        runQueuedMailTasks();

        verify(javaMailSender, times(1)).send(any(MimeMessage.class));
    }

    @Test
    void sendWaitlistOfferEmail_whenMailEnabled_shouldCallMailSender() {
        ReflectionTestUtils.setField(emailService, "mailEnabled", true);

        User customer = User.builder().email("waitlist.user@gmail.com").fullName("Tran Thi B").build();
        Event event = Event.builder().title("Startup Workshop").build();
        TicketType ticketType = TicketType.builder().name("General Admission").event(event).build();
        WaitlistEntry entry = WaitlistEntry.builder().customer(customer).ticketType(ticketType).build();

        WaitlistOffer offer = WaitlistOffer.builder()
                .waitlistEntry(entry)
                .ticketType(ticketType)
                .quantity(2)
                .expiresAt(Instant.now().plusSeconds(900))
                .build();
        offer.setId("offer-001");

        emailService.sendWaitlistOfferEmail(offer);
        runQueuedMailTasks();

        verify(javaMailSender, times(1)).send(any(MimeMessage.class));
    }

    @Test
    void sendSingleTicketEmail_whenMailEnabled_shouldCallMailSender() {
        ReflectionTestUtils.setField(emailService, "mailEnabled", true);

        User customer = User.builder().email("user@gmail.com").fullName("Le Van C").build();
        Event event = Event.builder().title("Art Exhibition").build();
        TicketType ticketType = TicketType.builder().name("VIP Early Bird").event(event).build();

        Ticket ticket = Ticket.builder()
                .ticketCode("EVH-SINGLE-TICKET-01")
                .customer(customer)
                .ticketType(ticketType)
                .build();

        emailService.sendSingleTicketEmail(ticket, "ticket-1.event-1.1.signature");
        runQueuedMailTasks();

        verify(javaMailSender, times(1)).send(any(MimeMessage.class));
    }

    @Test
    void sendStaffInviteEmail_whenMailEnabled_shouldCallMailSender() {
        ReflectionTestUtils.setField(emailService, "mailEnabled", true);

        emailService.sendStaffInviteEmail("staff@example.test", "Art <Exhibition>", "Organizer",
                "http://localhost:5173/staff-invite/token", java.time.Instant.now());
        runQueuedMailTasks();

        verify(javaMailSender, times(1)).send(any(MimeMessage.class));
    }
}
