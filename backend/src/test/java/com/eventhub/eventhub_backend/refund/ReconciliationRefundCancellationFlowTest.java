package com.eventhub.eventhub_backend.refund;

import com.eventhub.eventhub_backend.booking.entity.Booking;
import com.eventhub.eventhub_backend.booking.entity.BookingItem;
import com.eventhub.eventhub_backend.booking.entity.BookingStatus;
import com.eventhub.eventhub_backend.common.exception.AppException;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.config.BookingScheduler;
import com.eventhub.eventhub_backend.config.EventScheduler;
import com.eventhub.eventhub_backend.config.WaitlistScheduler;
import com.eventhub.eventhub_backend.event.cancellation.EventCancellationProcessor;
import com.eventhub.eventhub_backend.event.cancellation.EventCancellationResponse;
import com.eventhub.eventhub_backend.event.cancellation.EventCancellationService;
import com.eventhub.eventhub_backend.event.cancellation.EventCancellationStatus;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.event.entity.EventStatus;
import com.eventhub.eventhub_backend.notification.service.EmailService;
import com.eventhub.eventhub_backend.payment.config.VNPayConfig;
import com.eventhub.eventhub_backend.payment.dto.request.CreatePaymentUrlRequest;
import com.eventhub.eventhub_backend.payment.gateway.GatewayQueryResult;
import com.eventhub.eventhub_backend.payment.gateway.GatewayRefundResult;
import com.eventhub.eventhub_backend.payment.gateway.PaymentGateway;
import com.eventhub.eventhub_backend.payment.gateway.PaymentGateways;
import com.eventhub.eventhub_backend.payment.reconciliation.PaymentReconciliationService;
import com.eventhub.eventhub_backend.payment.reconciliation.ReconciliationReportService;
import com.eventhub.eventhub_backend.payment.reconciliation.ReconciliationRunResult;
import com.eventhub.eventhub_backend.payment.service.VnpayPaymentService;
import com.eventhub.eventhub_backend.refund.dto.RefundQuoteResponse;
import com.eventhub.eventhub_backend.refund.dto.RefundResponse;
import com.eventhub.eventhub_backend.refund.entity.RefundPolicy;
import com.eventhub.eventhub_backend.refund.entity.RefundStatus;
import com.eventhub.eventhub_backend.refund.service.RefundProcessor;
import com.eventhub.eventhub_backend.refund.service.RefundService;
import com.eventhub.eventhub_backend.support.EnabledIfPostgresAvailable;
import com.eventhub.eventhub_backend.support.PostgresTestDatabase;
import com.eventhub.eventhub_backend.ticket.entity.TicketType;
import com.eventhub.eventhub_backend.user.entity.Role;
import com.eventhub.eventhub_backend.user.entity.Status;
import com.eventhub.eventhub_backend.user.entity.User;
import com.eventhub.eventhub_backend.user.service.CurrentUserService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Mục 2.5–2.7 trên PostgreSQL thật: đối soát khi IPN không tới, hoàn tiền theo chính sách và
 * hủy sự kiện. Cổng thanh toán là bản giả (không gọi VNPay thật).
 */
@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.jpa.show-sql=false",
        "spring.datasource.driver-class-name=org.postgresql.Driver",
        "spring.datasource.hikari.maximum-pool-size=6",
        "jwt.secret=refund-flow-test-only-not-a-real-secret-0123456789abcdef",
        "jwt.expiration=3600000"
})
@EnabledIfPostgresAvailable
@Timeout(60)
class ReconciliationRefundCancellationFlowTest {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        PostgresTestDatabase.Connection db = PostgresTestDatabase.get();
        registry.add("spring.datasource.url", db::url);
        registry.add("spring.datasource.username", db::username);
        registry.add("spring.datasource.password", db::password);
    }

    private static final DateTimeFormatter VNP_DATE = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    @Autowired EntityManager em;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired JdbcTemplate jdbc;
    @Autowired VnpayPaymentService vnpay;
    @Autowired VNPayConfig vnpayConfig;
    @Autowired PaymentReconciliationService reconciliation;
    @Autowired ReconciliationReportService reportService;
    @Autowired RefundService refunds;
    @Autowired RefundProcessor refundProcessor;
    @Autowired EventCancellationService cancellations;
    @Autowired EventCancellationProcessor cancellationProcessor;
    @MockitoBean PaymentGateways gateways;
    @MockitoBean EmailService emailService;
    @MockitoBean CurrentUserService currentUser;
    @MockitoBean BookingScheduler bookingScheduler;
    @MockitoBean EventScheduler eventScheduler;
    @MockitoBean WaitlistScheduler waitlistScheduler;

    private final PaymentGateway gateway = mock(PaymentGateway.class);
    private TransactionTemplate tx;
    private String customerId;
    private String organizerId;
    private String adminId;
    private String eventId;
    private String ticketTypeId;
    private String bookingId;

    @BeforeEach
    void fixture() {
        tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            User customer = user(Role.CUSTOMER);
            User organizer = user(Role.ORGANIZER);
            User admin = user(Role.ADMIN);
            // Bắt đầu sau 3 ngày: FLEXIBLE hoàn 100%, STANDARD hoàn 50%.
            Event event = Event.builder().title("Refund event").location("Test location")
                    .startAt(Instant.now().plus(3, ChronoUnit.DAYS)).endAt(Instant.now().plus(3, ChronoUnit.DAYS).plusSeconds(7200))
                    .status(EventStatus.PUBLISHED).organizer(organizer).refundPolicy(RefundPolicy.FLEXIBLE).build();
            em.persist(event);
            TicketType type = TicketType.builder().name("Standard").price(BigDecimal.TEN)
                    .quantity(10).soldQuantity(2).event(event).build();
            em.persist(type);
            Booking booking = pendingBooking(customer, type, RefundPolicy.FLEXIBLE);
            em.flush();
            customerId = customer.getId(); organizerId = organizer.getId(); adminId = admin.getId();
            eventId = event.getId(); ticketTypeId = type.getId(); bookingId = booking.getId();
        });
        when(gateways.providers()).thenReturn(Set.of("VNPAY"));
        when(gateways.find("VNPAY")).thenReturn(Optional.of(gateway));
        when(gateway.provider()).thenReturn("VNPAY");
        actAs(customerId, Role.CUSTOMER);
    }

    @AfterEach
    void cleanup() {
        if (eventId == null) return;
        tx.executeWithoutResult(status -> {
            String ofEvent = "select b.id from bookings b join booking_items i on i.booking_id = b.id "
                    + "join ticket_types t on t.id = i.ticket_type_id where t.event_id = ?";
            jdbc.update("delete from refunds where booking_id in (" + ofEvent + ")", eventId);
            jdbc.update("delete from payment_attempts where booking_id in (" + ofEvent + ")", eventId);
            jdbc.update("delete from issued_tickets where booking_id in (" + ofEvent + ")", eventId);
            jdbc.update("delete from payments where booking_id in (" + ofEvent + ")", eventId);
            List<String> ids = jdbc.queryForList(ofEvent, String.class, eventId);
            jdbc.update("delete from booking_items where ticket_type_id = ?", ticketTypeId);
            ids.forEach(id -> jdbc.update("delete from bookings where id = ?", id));
            jdbc.update("delete from event_cancellations where event_id = ?", eventId);
            jdbc.update("delete from ticket_types where event_id = ?", eventId);
            jdbc.update("delete from events where id = ?", eventId);
            jdbc.update("delete from audit_logs where actor_id in (?, ?, ?) or target_id = ?", customerId, organizerId, adminId, eventId);
            jdbc.update("delete from users where id in (?, ?, ?)", customerId, organizerId, adminId);
        });
    }

    // ---------- 2.5 Đối soát ----------

    @Test
    void reconciliationConfirmsPaymentWhoseIpnNeverArrived() {
        String txnRef = createUrlAgedTenMinutes();
        when(gateway.query(any())).thenReturn(new GatewayQueryResult(GatewayQueryResult.Status.PAID,
                new BigDecimal("20.00"), "14001234", "00", Instant.now(), "ok", "raw"));

        ReconciliationRunResult run = reconciliation.reconcile(Instant.now());

        assertEquals(1, run.checked());
        assertEquals(1, run.confirmed());
        assertEquals(BookingStatus.CONFIRMED, bookingStatus(bookingId));
        assertEquals("SUCCESS", attemptStatus(txnRef));
        assertEquals(2, tickets(bookingId));
        // Lượt sau không hỏi lại attempt đã có kết quả.
        assertEquals(0, reconciliation.reconcile(Instant.now().plusSeconds(3600)).checked());
        verify(gateway, times(1)).query(any());
    }

    @Test
    void reconciliationFlagsAmountMismatchInsteadOfConfirming() {
        String txnRef = createUrlAgedTenMinutes();
        when(gateway.query(any())).thenReturn(new GatewayQueryResult(GatewayQueryResult.Status.PAID,
                new BigDecimal("5.00"), "14001234", "00", Instant.now(), "ok", "raw"));

        assertEquals(1, reconciliation.reconcile(Instant.now()).mismatches());

        assertEquals(BookingStatus.PENDING_PAYMENT, bookingStatus(bookingId));
        assertEquals("PENDING", attemptStatus(txnRef));
        String note = jdbc.queryForObject("select reconcile_note from payment_attempts where txn_ref = ?", String.class, txnRef);
        assertTrue(note.contains("5.00"));
        assertTrue(reportService.build().flaggedAttempts().stream().anyMatch(r -> r.txnRef().equals(txnRef)));
    }

    @Test
    void reconciliationRecordsFailureAndKeepsBookingPayable() {
        String txnRef = createUrlAgedTenMinutes();
        when(gateway.query(any())).thenReturn(new GatewayQueryResult(GatewayQueryResult.Status.FAILED,
                null, null, "00", null, "cancelled", "raw"));

        assertEquals(1, reconciliation.reconcile(Instant.now()).failed());

        assertEquals("FAILED", attemptStatus(txnRef));
        assertEquals(BookingStatus.PENDING_PAYMENT, bookingStatus(bookingId));
    }

    @Test
    void recentAttemptsAreLeftForTheIpn() {
        createUrl();
        assertEquals(0, reconciliation.reconcile(Instant.now()).checked());
        verifyNoInteractions(gateway);
    }

    // ---------- 2.6 Hoàn tiền ----------

    @Test
    void customerRefundIsApprovedThenSentToGateway() {
        pay(bookingId);
        RefundQuoteResponse quote = refunds.quote(bookingId);
        assertTrue(quote.eligible());
        assertEquals(100, quote.percent());
        assertEquals(0, new BigDecimal("20").compareTo(quote.amount()));

        RefundResponse requested = refunds.request(bookingId, "Bận việc");
        assertEquals(RefundStatus.REQUESTED, requested.status());
        assertThrows(AppException.class, () -> refunds.request(bookingId, "lần hai"), "Không gửi hai yêu cầu");

        actAs(adminId, Role.ADMIN);
        RefundResponse approved = refunds.approve(requested.id(), "ok");
        assertEquals(RefundStatus.APPROVED, approved.status());
        assertEquals(BookingStatus.REFUNDED, bookingStatus(bookingId));
        assertEquals(0, sold(), "Chỗ đã trả về kho");
        assertEquals(2, jdbc.queryForObject("select count(*) from issued_tickets where booking_id = ? and status = 'CANCELLED'",
                Integer.class, bookingId));

        when(gateway.refund(any(), any(), anyString(), anyString()))
                .thenReturn(new GatewayRefundResult(GatewayRefundResult.Status.SUCCEEDED, "RF-1", "00", "ok"));
        assertEquals(1, refundProcessor.processDue(Instant.now().plusSeconds(1)));
        assertEquals("SUCCEEDED", refundStatus(requested.id()));
        assertEquals(0, refundProcessor.processDue(Instant.now().plusSeconds(60)), "Không hoàn hai lần");
        verify(gateway, times(1)).refund(any(), eq(new BigDecimal("20.00")), anyString(), anyString());
    }

    @Test
    void standardPolicyGivesHalfInsideSevenDaysAndNoRefundPolicyBlocksRequests() {
        jdbc.update("update bookings set refund_policy = 'STANDARD' where id = ?", bookingId);
        pay(bookingId);
        RefundQuoteResponse standard = refunds.quote(bookingId);
        assertEquals(50, standard.percent());
        assertEquals(0, new BigDecimal("10").compareTo(standard.amount()));

        jdbc.update("update bookings set refund_policy = 'NO_REFUND' where id = ?", bookingId);
        assertFalse(refunds.quote(bookingId).eligible());
        AppException e = assertThrows(AppException.class, () -> refunds.request(bookingId, null));
        assertEquals(ErrorCode.REFUND_NOT_ALLOWED, e.getErrorCode());
    }

    @Test
    void gatewayErrorsBackOffThenFailAndAdminCanRetry() {
        pay(bookingId);
        String refundId = refunds.request(bookingId, null).id();
        actAs(adminId, Role.ADMIN);
        refunds.approve(refundId, null);
        when(gateway.refund(any(), any(), anyString(), anyString())).thenReturn(GatewayRefundResult.error("timeout"));

        Instant now = Instant.now().plusSeconds(1);
        for (int i = 0; i < 5; i++) {
            assertEquals(1, refundProcessor.processDue(now));
            now = now.plus(1, ChronoUnit.HOURS);
        }
        assertEquals("FAILED", refundStatus(refundId));
        assertEquals(0, refundProcessor.processDue(now), "Hết lượt thì dừng, chờ admin");

        assertEquals(RefundStatus.APPROVED, refunds.retry(refundId).status());
        when(gateway.refund(any(), any(), anyString(), anyString()))
                .thenReturn(new GatewayRefundResult(GatewayRefundResult.Status.SUCCEEDED, "RF-2", "00", "ok"));
        assertEquals(1, refundProcessor.processDue(Instant.now().plus(1, ChronoUnit.DAYS)));
        assertEquals("SUCCEEDED", refundStatus(refundId));
    }

    @Test
    void stuckProcessingRefundIsFailedNotRetriedAutomatically() {
        pay(bookingId);
        String refundId = refunds.request(bookingId, null).id();
        actAs(adminId, Role.ADMIN);
        refunds.approve(refundId, null);
        jdbc.update("update refunds set status = 'PROCESSING', updated_at = now() - interval '2 hours' where id = ?", refundId);

        assertEquals(1, refundProcessor.failStuck(Instant.now()));
        assertEquals("FAILED", refundStatus(refundId));
        assertEquals(0, refundProcessor.processDue(Instant.now().plus(1, ChronoUnit.DAYS)));
        verify(gateway, never()).refund(any(), any(), anyString(), anyString());
    }

    // ---------- 2.7 Hủy sự kiện ----------

    @Test
    void organizerCancellationWithPaidBookingsWaitsForAdminThenRefundsEveryone() {
        pay(bookingId);
        String pendingId = tx.execute(status -> pendingBooking(em.find(User.class, customerId),
                em.find(TicketType.class, ticketTypeId), RefundPolicy.FLEXIBLE).getId());
        jdbc.update("update ticket_types set sold_quantity = 4 where id = ?", ticketTypeId);
        // Khách có yêu cầu hoàn theo chính sách đang chờ: bị thay bằng hoàn 100%.
        refunds.request(bookingId, "đổi ý");

        actAs(organizerId, Role.ORGANIZER);
        EventCancellationResponse requested = cancellations.request(eventId, "Ca sĩ ốm");
        assertEquals(EventCancellationStatus.REQUESTED, requested.status());
        assertEquals(EventStatus.PUBLISHED, eventStatus(), "Chưa duyệt thì vẫn bán");
        assertThrows(AppException.class, () -> cancellations.request(eventId, "lần hai"));

        actAs(adminId, Role.ADMIN);
        EventCancellationResponse done = cancellations.approve(requested.id(), "Đồng ý");

        assertEquals(EventCancellationStatus.COMPLETED, done.status());
        assertEquals(EventStatus.CANCELLED, eventStatus());
        assertEquals(BookingStatus.REFUNDED, bookingStatus(bookingId));
        assertEquals(BookingStatus.CANCELLED, bookingStatus(pendingId));
        assertEquals(2, sold(), "Chỉ trả chỗ của đơn chưa thanh toán");
        assertEquals(List.of("CUSTOMER_REQUEST:REJECTED", "EVENT_CANCELLED:APPROVED"), jdbc.queryForList(
                "select reason || ':' || status from refunds where booking_id = ? order by created_at", String.class, bookingId));
        assertEquals(0, new BigDecimal("20").compareTo(jdbc.queryForObject(
                "select amount from refunds where booking_id = ? and reason = 'EVENT_CANCELLED'", BigDecimal.class, bookingId)));
        verify(emailService, times(1)).sendEventCancelledEmail(argThat(b -> b.getId().equals(bookingId)), eq("Refund event"), any());

        // Chạy lại (giả lập app chết trước khi đánh dấu xong): không tạo thêm refund, không gửi thêm email.
        jdbc.update("update event_cancellations set status = 'APPROVED' where id = ?", requested.id());
        assertTrue(cancellationProcessor.process(requested.id()));
        assertEquals(1, jdbc.queryForObject("select count(*) from refunds where booking_id = ? and reason = 'EVENT_CANCELLED'",
                Integer.class, bookingId));
        verify(emailService, times(1)).sendEventCancelledEmail(any(), any(), any());
    }

    @Test
    void organizerCancellationWithoutPaidBookingsCompletesImmediately() {
        actAs(organizerId, Role.ORGANIZER);
        EventCancellationResponse done = cancellations.request(eventId, "Đổi lịch");

        assertEquals(EventCancellationStatus.COMPLETED, done.status());
        assertEquals(EventStatus.CANCELLED, eventStatus());
        assertEquals(BookingStatus.CANCELLED, bookingStatus(bookingId));
        assertEquals(0, sold());
    }

    @Test
    void adminRejectionKeepsEventOnSale() {
        pay(bookingId);
        actAs(organizerId, Role.ORGANIZER);
        String id = cancellations.request(eventId, "Thử").id();
        actAs(adminId, Role.ADMIN);
        assertEquals(EventCancellationStatus.REJECTED, cancellations.reject(id, "Không đủ lý do").status());
        assertEquals(EventStatus.PUBLISHED, eventStatus());
        assertEquals(BookingStatus.CONFIRMED, bookingStatus(bookingId));
        // Bị từ chối thì được gửi yêu cầu mới.
        actAs(organizerId, Role.ORGANIZER);
        assertEquals(EventCancellationStatus.REQUESTED, cancellations.request(eventId, "Lần hai").status());
    }

    @Test
    void anotherOrganizerCannotCancel() {
        actAs(customerId, Role.ORGANIZER);
        AppException e = assertThrows(AppException.class, () -> cancellations.request(eventId, "x"));
        assertEquals(ErrorCode.UNAUTHORIZED, e.getErrorCode());
    }

    // ---------- Hỗ trợ ----------

    private User user(Role role) {
        User u = User.builder().email(UUID.randomUUID() + "@example.test").password("test-only-hash")
                .fullName(role + " fixture").role(role).status(Status.ACTIVE).build();
        em.persist(u);
        return u;
    }

    private Booking pendingBooking(User customer, TicketType type, RefundPolicy policy) {
        Booking booking = Booking.builder().customer(customer).status(BookingStatus.PENDING_PAYMENT)
                .holdExpiresAt(Instant.now().plus(15, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS))
                .totalAmount(new BigDecimal("20.00")).refundPolicy(policy).build();
        booking.setItems(List.of(BookingItem.builder().booking(booking).ticketType(type)
                .quantity(2).unitPrice(BigDecimal.TEN).subtotal(new BigDecimal("20.00")).build()));
        em.persist(booking);
        em.flush();
        return booking;
    }

    private void actAs(String id, Role role) {
        when(currentUser.getCurrentUserId()).thenReturn(id);
        when(currentUser.getCurrentUserRole()).thenReturn(role);
    }

    private String createUrl() {
        return vnpay.createPaymentUrl(CreatePaymentUrlRequest.builder().bookingId(bookingId).build(), "127.0.0.1").getTxnRef();
    }

    private String createUrlAgedTenMinutes() {
        String txnRef = createUrl();
        jdbc.update("update payment_attempts set created_at = now() - interval '10 minutes' where txn_ref = ?", txnRef);
        return txnRef;
    }

    /** Thanh toán qua IPN có chữ ký hợp lệ. */
    private void pay(String id) {
        String txnRef = createUrl();
        Map<String, String> p = new HashMap<>();
        p.put("vnp_TmnCode", vnpayConfig.getVnpTmnCode());
        p.put("vnp_Amount", "2000");
        p.put("vnp_BankCode", "NCB");
        p.put("vnp_TxnRef", txnRef);
        p.put("vnp_TransactionNo", "14009999");
        p.put("vnp_ResponseCode", "00");
        p.put("vnp_TransactionStatus", "00");
        p.put("vnp_PayDate", VNP_DATE.format(Instant.now()));
        p.put("vnp_OrderInfo", "Thanh toan ve EventHub");
        p.put("vnp_SecureHash", vnpayConfig.hashAllFields(new HashMap<>(p)));
        assertEquals("00", vnpay.handleIpn(p).get("RspCode"));
        assertEquals(BookingStatus.CONFIRMED, bookingStatus(id));
    }

    private BookingStatus bookingStatus(String id) {
        return BookingStatus.valueOf(jdbc.queryForObject("select status from bookings where id = ?", String.class, id));
    }

    private EventStatus eventStatus() {
        return EventStatus.valueOf(jdbc.queryForObject("select status from events where id = ?", String.class, eventId));
    }

    private String attemptStatus(String txnRef) {
        return jdbc.queryForObject("select status from payment_attempts where txn_ref = ?", String.class, txnRef);
    }

    private String refundStatus(String id) {
        return jdbc.queryForObject("select status from refunds where id = ?", String.class, id);
    }

    private int sold() {
        return jdbc.queryForObject("select sold_quantity from ticket_types where id = ?", Integer.class, ticketTypeId);
    }

    private int tickets(String id) {
        return jdbc.queryForObject("select count(*) from issued_tickets where booking_id = ?", Integer.class, id);
    }
}
