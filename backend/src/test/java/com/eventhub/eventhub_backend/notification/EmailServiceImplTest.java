package com.eventhub.eventhub_backend.notification;

import com.eventhub.eventhub_backend.booking.entity.Booking;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.notification.outbox.EmailOutbox;
import com.eventhub.eventhub_backend.notification.service.Impl.EmailServiceImpl;
import com.eventhub.eventhub_backend.notification.service.QRCodeService;
import com.eventhub.eventhub_backend.refund.entity.RefundReason;
import com.eventhub.eventhub_backend.ticket.entity.TicketType;
import com.eventhub.eventhub_backend.ticketing.dto.response.TicketResponse;
import com.eventhub.eventhub_backend.ticketing.entity.Ticket;
import com.eventhub.eventhub_backend.user.entity.User;
import com.eventhub.eventhub_backend.waitlist.entity.WaitlistEntry;
import com.eventhub.eventhub_backend.waitlist.entity.WaitlistOffer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Email được dựng ngay trong transaction của caller rồi ghi vào outbox; việc gửi thuộc OutboxDispatcher. */
class EmailServiceImplTest {

    private final QRCodeService qrCodeService = mock(QRCodeService.class);
    private final EmailOutbox outbox = mock(EmailOutbox.class);
    private EmailServiceImpl emailService;

    @BeforeEach
    void setUp() {
        emailService = new EmailServiceImpl(qrCodeService, outbox);
        ReflectionTestUtils.setField(emailService, "frontendUrl", "http://localhost:5173");
        when(qrCodeService.generateQRCodeBase64(any(), anyInt(), anyInt()))
                .thenReturn("data:image/png;base64,mockQrCodeBase64String");
    }

    private Booking paidBooking(String id) {
        User customer = User.builder().email("buyer@gmail.com").fullName("Nguyen Van A").build();
        Booking booking = Booking.builder().customer(customer).totalAmount(BigDecimal.valueOf(500000)).build();
        booking.setId(id);
        return booking;
    }

    private TicketResponse ticketFor(String bookingId) {
        return TicketResponse.builder()
                .ticketCode("ABCDEFGHJK0123456789ABCDEF")
                .qrPayload("ticket-1.event-1.1.signature")
                .ticketTypeName("Standard")
                .eventTitle("Music Festival 2026")
                .build();
    }

    private String enqueuedHtml(String kind, String recipient) {
        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(outbox).enqueue(eq(kind), eq(recipient), any(), html.capture());
        return html.getValue();
    }

    @Test
    void ticketConfirmationIsRenderedImmediatelyWithEveryQr() {
        Booking booking = paidBooking("booking-1");

        emailService.sendTicketConfirmationEmail(booking, List.of(ticketFor("booking-1"), ticketFor("booking-1")));
        // Nội dung đã nằm trong outbox: đổi entity sau đó không ảnh hưởng email.
        booking.setCustomer(null);

        String html = enqueuedHtml("TICKET_CONFIRMATION", "buyer@gmail.com");
        assertThat(html).contains("Music Festival 2026", "ABCDEFGHJK0123456789ABCDEF", "mockQrCodeBase64String");
        verify(qrCodeService, times(2)).generateQRCodeBase64(eq("ticket-1.event-1.1.signature"), anyInt(), anyInt());
    }

    @Test
    void missingCustomerEnqueuesNothing() {
        emailService.sendTicketConfirmationEmail(Booking.builder().build(), List.of());
        emailService.sendRefundNoticeEmail(null, BigDecimal.TEN, RefundReason.NO_INVENTORY);
        verifyNoInteractions(outbox);
    }

    @Test
    void waitlistOfferEmailGoesToTheWaitingCustomer() {
        User customer = User.builder().email("wait@gmail.com").fullName("Tran Thi B").build();
        TicketType type = TicketType.builder().name("VIP").event(Event.builder().title("Jazz Night").build()).build();
        WaitlistOffer offer = WaitlistOffer.builder()
                .waitlistEntry(WaitlistEntry.builder().customer(customer).build())
                .ticketType(type).quantity(2).expiresAt(Instant.now().plusSeconds(900)).build();

        emailService.sendWaitlistOfferEmail(offer);

        assertThat(enqueuedHtml("WAITLIST_OFFER", "wait@gmail.com")).contains("Jazz Night", "VIP");
    }

    @Test
    void singleTicketEmailUsesTheSignedQrPassedIn() {
        User customer = User.builder().email("user@gmail.com").fullName("Le Van C").build();
        Ticket ticket = Ticket.builder().ticketCode("ABCDEFGHJK0123456789ABCDEF").customer(customer)
                .ticketType(TicketType.builder().name("VIP").event(Event.builder().title("Art").build()).build()).build();

        emailService.sendSingleTicketEmail(ticket, "ticket-1.event-1.2.sig");

        verify(qrCodeService).generateQRCodeBase64(eq("ticket-1.event-1.2.sig"), anyInt(), anyInt());
        assertThat(enqueuedHtml("TICKET_RESEND", "user@gmail.com")).contains("ABCDEFGHJK0123456789ABCDEF");
    }

    @Test
    void staffInviteEscapesEventTitle() {
        emailService.sendStaffInviteEmail("staff@example.test", "Art <Exhibition>", "Organizer",
                "http://localhost:5173/staff-invite/token", Instant.now());

        assertThat(enqueuedHtml("STAFF_INVITE", "staff@example.test"))
                .contains("Art &lt;Exhibition&gt;", "http://localhost:5173/staff-invite/token")
                .doesNotContain("<Exhibition>");
    }

    @Test
    void refundNoticeExplainsReason() {
        emailService.sendRefundNoticeEmail(paidBooking("booking-2"), BigDecimal.valueOf(300000), RefundReason.NO_INVENTORY);

        assertThat(enqueuedHtml("REFUND_NOTICE", "buyer@gmail.com")).contains("booking-2", "bán hết");
    }
}
