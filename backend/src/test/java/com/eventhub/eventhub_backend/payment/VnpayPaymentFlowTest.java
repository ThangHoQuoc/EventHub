package com.eventhub.eventhub_backend.payment;

import com.eventhub.eventhub_backend.booking.entity.Booking;
import com.eventhub.eventhub_backend.booking.entity.BookingItem;
import com.eventhub.eventhub_backend.booking.entity.BookingStatus;
import com.eventhub.eventhub_backend.booking.service.BookingService;
import com.eventhub.eventhub_backend.common.exception.AppException;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.config.BookingScheduler;
import com.eventhub.eventhub_backend.config.EventScheduler;
import com.eventhub.eventhub_backend.config.WaitlistScheduler;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.event.entity.EventStatus;
import com.eventhub.eventhub_backend.notification.service.EmailService;
import com.eventhub.eventhub_backend.payment.config.VNPayConfig;
import com.eventhub.eventhub_backend.payment.dto.request.CreatePaymentUrlRequest;
import com.eventhub.eventhub_backend.payment.dto.response.PaymentAttemptResponse;
import com.eventhub.eventhub_backend.payment.dto.response.PaymentResultResponse;
import com.eventhub.eventhub_backend.payment.dto.response.PaymentUrlResponse;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttemptStatus;
import com.eventhub.eventhub_backend.payment.service.VnpayPaymentService;
import com.eventhub.eventhub_backend.refund.entity.RefundReason;
import com.eventhub.eventhub_backend.support.EnabledIfPostgresAvailable;
import com.eventhub.eventhub_backend.support.PostgresTestDatabase;
import com.eventhub.eventhub_backend.ticket.entity.TicketType;
import com.eventhub.eventhub_backend.ticketing.service.TicketService;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Luồng VNPay đầu-cuối trên PostgreSQL thật (schema Flyway): tạo link, IPN, return URL,
 * thanh toán trễ, trùng, sự kiện bị hủy, link cũ. Chữ ký được tạo bằng chính VNPayConfig.
 */
@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.jpa.show-sql=false",
        "spring.datasource.driver-class-name=org.postgresql.Driver",
        "spring.datasource.hikari.maximum-pool-size=6",
        "spring.datasource.hikari.connection-init-sql=SET lock_timeout = '8s'",
        "jwt.secret=payment-flow-test-only-not-a-real-secret-0123456789abcdef",
        "jwt.expiration=3600000"
})
@EnabledIfPostgresAvailable
@Timeout(60)
@org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
class VnpayPaymentFlowTest {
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
    @Autowired BookingService bookings;
    @Autowired VNPayConfig vnpayConfig;
    @Autowired io.micrometer.core.instrument.MeterRegistry meterRegistry;
    @MockitoSpyBean TicketService ticketService;
    @MockitoBean EmailService emailService;
    @MockitoBean CurrentUserService currentUser;
    @MockitoBean BookingScheduler bookingScheduler;
    @MockitoBean EventScheduler eventScheduler;
    @MockitoBean WaitlistScheduler waitlistScheduler;

    private TransactionTemplate tx;
    private String userId;
    private String eventId;
    private String ticketTypeId;
    private String bookingId;

    @BeforeEach
    void fixture() {
        tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            User user = User.builder().email(UUID.randomUUID() + "@example.test")
                    .password("test-only-hash").fullName("Payment fixture")
                    .role(Role.CUSTOMER).status(Status.ACTIVE).build();
            em.persist(user);
            Event event = Event.builder().title("Payment event").location("Test location")
                    .startAt(Instant.now().plusSeconds(3600)).endAt(Instant.now().plusSeconds(7200))
                    .status(EventStatus.PUBLISHED).organizer(user).build();
            em.persist(event);
            // 10 vé, 2 đang được giữ cho booking của test.
            TicketType type = TicketType.builder().name("Standard").price(BigDecimal.TEN)
                    .quantity(10).soldQuantity(2).event(event).build();
            em.persist(type);
            Booking booking = Booking.builder().customer(user).status(BookingStatus.PENDING_PAYMENT)
                    .holdExpiresAt(Instant.now().plus(15, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS))
                    .totalAmount(new BigDecimal("20.00")).build();
            booking.setItems(List.of(BookingItem.builder().booking(booking).ticketType(type)
                    .quantity(2).unitPrice(BigDecimal.TEN).subtotal(new BigDecimal("20.00")).build()));
            em.persist(booking);
            em.flush();
            userId = user.getId(); eventId = event.getId();
            ticketTypeId = type.getId(); bookingId = booking.getId();
        });
        when(currentUser.getCurrentUserId()).thenReturn(userId);
        when(currentUser.getCurrentUserRole()).thenReturn(Role.CUSTOMER);
    }

    @AfterEach
    void cleanup() {
        if (bookingId == null) return;
        tx.executeWithoutResult(status -> {
            String ofCustomer = "select id from bookings where customer_id = ?";
            jdbc.update("delete from refunds where booking_id in (" + ofCustomer + ")", userId);
            jdbc.update("delete from payment_attempts where booking_id in (" + ofCustomer + ")", userId);
            jdbc.update("delete from issued_tickets where booking_id in (" + ofCustomer + ")", userId);
            jdbc.update("delete from payments where booking_id in (" + ofCustomer + ")", userId);
            jdbc.update("delete from booking_items where booking_id in (" + ofCustomer + ")", userId);
            jdbc.update("delete from bookings where customer_id = ?", userId);
            jdbc.update("delete from ticket_types where event_id = ?", eventId);
            jdbc.update("delete from events where id = ?", eventId);
            jdbc.update("delete from users where id = ?", userId);
        });
    }

    // ---------- Tạo link ----------

    @Test
    void paymentLinkExpiresExactlyWhenHoldExpiresAndCarriesBookingIdOnReturnUrl() {
        PaymentUrlResponse url = createUrl();
        Map<String, String> query = query(url.getPaymentUrl());
        Instant hold = jdbc.queryForObject("select hold_expires_at from bookings where id = ?", Timestamp.class, bookingId).toInstant();

        assertEquals(VNP_DATE.format(hold), query.get("vnp_ExpireDate"));
        assertEquals(hold, url.getExpiresAt());
        assertEquals(url.getTxnRef(), query.get("vnp_TxnRef"));
        assertNotEquals(bookingId, url.getTxnRef(), "Mỗi lần thanh toán có TxnRef riêng");
        assertEquals("2000", query.get("vnp_Amount"));
        assertTrue(query.get("vnp_ReturnUrl").endsWith("bookingId=" + bookingId));
        Map<String, String> signed = new HashMap<>(query);
        signed.remove("vnp_SecureHash");
        assertEquals(vnpayConfig.hashAllFields(signed), query.get("vnp_SecureHash"));
    }

    @Test
    void refusesNewLinkWhenLessThanTwoMinutesOfHoldRemain() {
        setHold(Instant.now().plusSeconds(60));
        assertError(ErrorCode.PAYMENT_WINDOW_TOO_SHORT, this::createUrl);
    }

    @Test
    void refusesLinkForAnotherCustomersBooking() {
        when(currentUser.getCurrentUserId()).thenReturn("someone-else");
        assertError(ErrorCode.UNAUTHORIZED, this::createUrl);
    }

    // ---------- IPN cơ bản ----------

    @Test
    void failedAttemptThenSuccessfulRetryKeepsBothAttempts() {
        String first = createUrl().getTxnRef();
        assertRsp("00", vnpay.handleIpn(failed(first)));
        assertEquals(BookingStatus.PENDING_PAYMENT, bookingStatus(), "Thất bại không hủy đơn: khách thử lại được");

        String second = createUrl().getTxnRef();
        assertRsp("00", vnpay.handleIpn(paid(second)));

        assertEquals(BookingStatus.CONFIRMED, bookingStatus());
        assertEquals(2, tickets());
        List<PaymentAttemptResponse> attempts = vnpay.getAttempts(bookingId);
        assertEquals(List.of(first, second), attempts.stream().map(PaymentAttemptResponse::getTxnRef).toList());
        assertEquals(List.of(PaymentAttemptStatus.FAILED, PaymentAttemptStatus.SUCCESS),
                attempts.stream().map(PaymentAttemptResponse::getStatus).toList());
    }

    /**
     * Mục 1.6: một đơn truy được trong log bằng một id. Dòng log tạo link và dòng log ghi nhận IPN đều mang
     * bookingId; dòng trong request mang requestId của request đó. Bộ đếm thanh toán tách lần đầu với lần lặp.
     */
    @Test
    void paymentFlowIsTraceableInLogsAndCountedInMetrics(org.springframework.boot.test.system.CapturedOutput output) {
        double before = settled("SUCCESS", "false");
        double duplicatesBefore = settled("SUCCESS", "true");
        org.slf4j.MDC.put(com.eventhub.eventhub_backend.common.observability.LogContext.REQUEST_ID, "trace-test-req-1");
        String txnRef;
        try {
            txnRef = createUrl().getTxnRef();
        } finally {
            org.slf4j.MDC.remove(com.eventhub.eventhub_backend.common.observability.LogContext.REQUEST_ID);
        }
        assertRsp("00", vnpay.handleIpn(paid(txnRef)));
        assertRsp("02", vnpay.handleIpn(paid(txnRef)));

        org.assertj.core.api.Assertions.assertThat(output.getOut())
                .contains("[trace-test-req-1 " + bookingId + "]")
                .contains("Payment attempt " + txnRef + " created")
                .contains(bookingId + "] ")
                .contains("Payment " + txnRef + " settled: attempt=SUCCESS booking=CONFIRMED");
        assertEquals(before + 1, settled("SUCCESS", "false"));
        assertEquals(duplicatesBefore + 1, settled("SUCCESS", "true"));
    }

    private double settled(String result, String duplicate) {
        io.micrometer.core.instrument.Counter c = meterRegistry.find("eventhub.payment.settled")
                .tags("result", result, "duplicate", duplicate).counter();
        return c == null ? 0 : c.count();
    }

    @Test
    void duplicateIpnIssuesTicketsOnceAndAnswersAlreadyProcessed() {
        String txnRef = createUrl().getTxnRef();
        Map<String, String> ipn = paid(txnRef);
        assertRsp("00", vnpay.handleIpn(ipn));
        assertRsp("02", vnpay.handleIpn(ipn));
        assertRsp("02", vnpay.handleIpn(failed(txnRef)), "Kết quả cuối không bị ghi đè");

        assertEquals(2, tickets());
        assertEquals(1, payments());
        assertEquals(PaymentAttemptStatus.SUCCESS, attemptStatus(txnRef));
    }

    @Test
    void rejectsWrongAmountBadSignatureAndUnknownOrder() {
        String txnRef = createUrl().getTxnRef();

        Map<String, String> wrongAmount = new HashMap<>(paid(txnRef));
        wrongAmount.put("vnp_Amount", "100");
        assertRsp("04", vnpay.handleIpn(sign(wrongAmount)));

        Map<String, String> tampered = new HashMap<>(paid(txnRef));
        tampered.put("vnp_TransactionNo", "999");
        assertRsp("97", vnpay.handleIpn(tampered));

        assertRsp("01", vnpay.handleIpn(paid("EHUNKNOWN000000000000")));
        assertEquals(BookingStatus.PENDING_PAYMENT, bookingStatus());
        assertEquals(PaymentAttemptStatus.PENDING, attemptStatus(txnRef));
    }

    @Test
    void internalErrorAnswers99AndRollsBackSoVnpayCanRetry() {
        String txnRef = createUrl().getTxnRef();
        doThrow(new IllegalStateException("boom")).when(ticketService).issueTicketsForBooking(any());

        assertRsp("99", vnpay.handleIpn(paid(txnRef)));
        assertEquals(BookingStatus.PENDING_PAYMENT, bookingStatus());
        assertEquals(PaymentAttemptStatus.PENDING, attemptStatus(txnRef));
        assertEquals(0, payments());

        reset(ticketService);
        assertRsp("00", vnpay.handleIpn(paid(txnRef)), "VNPay gửi lại IPN thì xử lý bình thường");
        assertEquals(BookingStatus.CONFIRMED, bookingStatus());
    }

    // ---------- Thanh toán trễ, trùng, sự kiện hủy ----------

    @Test
    void latePaymentIsHonouredWhenSeatsAreStillAvailable() {
        String txnRef = createUrl().getTxnRef();
        expireHold();
        assertEquals(PaymentAttemptStatus.EXPIRED, attemptStatus(txnRef), "Hết hạn giữ chỗ thì attempt cũng hết hạn");
        assertEquals(0, sold());

        assertRsp("00", vnpay.handleIpn(paid(txnRef)));

        assertEquals(PaymentAttemptStatus.SUCCESS_LATE, attemptStatus(txnRef));
        assertEquals(BookingStatus.CONFIRMED, bookingStatus());
        assertEquals(2, sold());
        assertEquals(2, tickets());
        assertEquals(0, refunds());
    }

    @Test
    void latePaymentForSoldOutEventCreatesExactlyOneRefund() {
        String txnRef = createUrl().getTxnRef();
        expireHold();
        jdbc.update("update ticket_types set sold_quantity = 9 where id = ?", ticketTypeId); // còn 1 < 2

        assertRsp("00", vnpay.handleIpn(paid(txnRef)));
        assertRsp("02", vnpay.handleIpn(paid(txnRef)));

        assertEquals(PaymentAttemptStatus.REFUND_REQUIRED, attemptStatus(txnRef));
        assertEquals(BookingStatus.EXPIRED, bookingStatus());
        assertEquals(9, sold(), "Không giữ được một phần đơn");
        assertEquals(0, tickets());
        assertEquals(1, refunds());
        assertEquals("NO_INVENTORY", refundReason());
        verify(emailService, times(1)).sendRefundNoticeEmail(any(), eq(new BigDecimal("20.00")), eq(RefundReason.NO_INVENTORY));
    }

    @Test
    void secondSuccessfulPaymentForConfirmedBookingIsRefunded() {
        String first = createUrl().getTxnRef();
        String second = createUrl().getTxnRef();
        assertRsp("00", vnpay.handleIpn(paid(first)));
        assertRsp("00", vnpay.handleIpn(paid(second)));

        assertEquals(PaymentAttemptStatus.SUCCESS, attemptStatus(first));
        assertEquals(PaymentAttemptStatus.REFUND_REQUIRED, attemptStatus(second));
        assertEquals(2, tickets());
        assertEquals(1, refunds());
        assertEquals("DUPLICATE_PAYMENT", refundReason());
    }

    @Test
    void paymentForCancelledEventReleasesSeatsAndRefunds() {
        String txnRef = createUrl().getTxnRef();
        jdbc.update("update events set status = 'CANCELLED' where id = ?", eventId);

        assertRsp("00", vnpay.handleIpn(paid(txnRef)));

        assertEquals(BookingStatus.CANCELLED, bookingStatus());
        assertEquals(0, sold());
        assertEquals(0, tickets());
        assertEquals("EVENT_UNAVAILABLE", refundReason());
    }

    @Test
    void linkCreatedBeforeUpgradeWithBookingIdAsTxnRefStillWorks() {
        assertRsp("00", vnpay.handleIpn(paid(bookingId)));
        assertEquals(BookingStatus.CONFIRMED, bookingStatus());
        assertEquals(PaymentAttemptStatus.SUCCESS, attemptStatus(bookingId));
        assertRsp("02", vnpay.handleIpn(paid(bookingId)));
    }

    // ---------- Return URL ----------

    @Test
    void returnUrlWithExtraBookingIdParamSettlesAndLaterIpnIsAlreadyProcessed() {
        String txnRef = createUrl().getTxnRef();
        Map<String, String> params = new HashMap<>(paid(txnRef));
        params.put("bookingId", bookingId); // không nằm trong chữ ký

        PaymentResultResponse result = vnpay.handleReturn(params);

        assertEquals(bookingId, result.getBookingId());
        assertEquals(txnRef, result.getTxnRef());
        assertEquals(PaymentAttemptStatus.SUCCESS, result.getAttemptStatus());
        assertEquals(BookingStatus.CONFIRMED, result.getBookingStatus());
        assertFalse(result.isRefundRequired());
        assertRsp("02", vnpay.handleIpn(paid(txnRef)));
        assertEquals(2, tickets());
    }

    @Test
    void returnUrlWithBadSignatureIsRejected() {
        String txnRef = createUrl().getTxnRef();
        Map<String, String> params = new HashMap<>(paid(txnRef));
        params.put("vnp_Amount", "1");
        assertError(ErrorCode.INVALID_REQUEST, () -> vnpay.handleReturn(params));
        assertEquals(BookingStatus.PENDING_PAYMENT, bookingStatus());
    }

    @Test
    void simultaneousIpnAndReturnIssueTicketsOnce() throws Exception {
        String txnRef = createUrl().getTxnRef();
        Map<String, String> params = paid(txnRef);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Map<String, String>> ipn = pool.submit(() -> { start.await(); return vnpay.handleIpn(params); });
            Future<PaymentResultResponse> ret = pool.submit(() -> { start.await(); return vnpay.handleReturn(params); });
            start.countDown();
            String code = ipn.get(20, TimeUnit.SECONDS).get("RspCode");
            assertTrue(code.equals("00") || code.equals("02"), code);
            assertEquals(BookingStatus.CONFIRMED, ret.get(20, TimeUnit.SECONDS).getBookingStatus());
        } finally {
            pool.shutdownNow();
        }
        assertEquals(2, tickets());
        assertEquals(1, payments());
        verify(ticketService, times(1)).issueTicketsForBooking(any());
    }

    // ---------- Vé miễn phí ----------

    @Test
    void freeBookingIsConfirmedWithTicketsAndNeverGoesThroughVnpay() {
        // Mỗi khách chỉ có 1 đơn chờ thanh toán mỗi sự kiện: hủy đơn có phí của fixture trước.
        bookings.cancelBooking(bookingId);
        String freeTypeId = tx.execute(status -> {
            TicketType free = TicketType.builder().name("Free").price(BigDecimal.ZERO)
                    .quantity(50).soldQuantity(0).event(em.find(Event.class, eventId)).build();
            em.persist(free);
            return free.getId();
        });

        var booking = bookings.createBooking(com.eventhub.eventhub_backend.booking.dto.request.CreateBookingRequest.builder()
                .items(List.of(com.eventhub.eventhub_backend.booking.dto.request.BookingItemRequest.builder()
                        .ticketTypeId(freeTypeId).quantity(3).build()))
                .build());

        assertEquals(BookingStatus.CONFIRMED, booking.getStatus());
        assertEquals(0, booking.getTotalAmount().signum());
        assertEquals(3, jdbc.queryForObject("select count(*) from issued_tickets where booking_id = ?", Integer.class, booking.getId()));
        assertEquals(3, jdbc.queryForObject("select sold_quantity from ticket_types where id = ?", Integer.class, freeTypeId));
        assertEquals(0, jdbc.queryForObject("select count(*) from payments where booking_id = ?", Integer.class, booking.getId()));
        verify(emailService).sendTicketConfirmationEmail(any(), any());
        assertError(ErrorCode.BOOKING_NOT_PAYABLE, () -> vnpay.createPaymentUrl(
                CreatePaymentUrlRequest.builder().bookingId(booking.getId()).build(), "127.0.0.1"));
        bookings.expirePendingBookings(Instant.now().plusSeconds(3600));
        assertEquals("CONFIRMED", jdbc.queryForObject("select status from bookings where id = ?", String.class, booking.getId()),
                "Đơn miễn phí đã xác nhận, scheduler hết hạn không đụng tới");
        assertEquals(3, jdbc.queryForObject("select sold_quantity from ticket_types where id = ?", Integer.class, freeTypeId));
    }

    // ---------- Hỗ trợ ----------

    private PaymentUrlResponse createUrl() {
        return vnpay.createPaymentUrl(CreatePaymentUrlRequest.builder().bookingId(bookingId).build(), "127.0.0.1");
    }

    private Map<String, String> paid(String txnRef) {
        return callback(txnRef, "00", "00");
    }

    private Map<String, String> failed(String txnRef) {
        return callback(txnRef, "24", "02");
    }

    private Map<String, String> callback(String txnRef, String responseCode, String transactionStatus) {
        Map<String, String> p = new HashMap<>();
        p.put("vnp_TmnCode", vnpayConfig.getVnpTmnCode());
        p.put("vnp_Amount", "2000");
        p.put("vnp_BankCode", "NCB");
        p.put("vnp_TxnRef", txnRef);
        p.put("vnp_TransactionNo", "1400" + Math.abs(txnRef.hashCode() % 10000));
        p.put("vnp_ResponseCode", responseCode);
        p.put("vnp_TransactionStatus", transactionStatus);
        p.put("vnp_PayDate", VNP_DATE.format(Instant.now()));
        p.put("vnp_OrderInfo", "Thanh toan ve EventHub");
        return sign(p);
    }

    private Map<String, String> sign(Map<String, String> params) {
        Map<String, String> unsigned = new HashMap<>(params);
        unsigned.remove("vnp_SecureHash");
        Map<String, String> signed = new HashMap<>(unsigned);
        signed.put("vnp_SecureHash", vnpayConfig.hashAllFields(unsigned));
        return Collections.unmodifiableMap(signed);
    }

    private static Map<String, String> query(String url) {
        Map<String, String> out = new HashMap<>();
        for (String pair : url.substring(url.indexOf('?') + 1).split("&")) {
            int eq = pair.indexOf('=');
            out.put(URLDecoder.decode(pair.substring(0, eq), StandardCharsets.US_ASCII),
                    URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.US_ASCII));
        }
        return out;
    }

    private void setHold(Instant at) {
        jdbc.update("update bookings set hold_expires_at = ? where id = ?", Timestamp.from(at), bookingId);
    }

    private void expireHold() {
        setHold(Instant.now().minusSeconds(5));
        assertEquals(1, bookings.expirePendingBookings(Instant.now()));
        assertEquals(BookingStatus.EXPIRED, bookingStatus());
    }

    private BookingStatus bookingStatus() {
        return BookingStatus.valueOf(jdbc.queryForObject("select status from bookings where id = ?", String.class, bookingId));
    }

    private PaymentAttemptStatus attemptStatus(String txnRef) {
        return PaymentAttemptStatus.valueOf(jdbc.queryForObject(
                "select status from payment_attempts where txn_ref = ?", String.class, txnRef));
    }

    private int sold() {
        return jdbc.queryForObject("select sold_quantity from ticket_types where id = ?", Integer.class, ticketTypeId);
    }

    private int tickets() {
        return jdbc.queryForObject("select count(*) from issued_tickets where booking_id = ?", Integer.class, bookingId);
    }

    private int payments() {
        return jdbc.queryForObject("select count(*) from payments where booking_id = ?", Integer.class, bookingId);
    }

    private int refunds() {
        return jdbc.queryForObject("select count(*) from refunds where booking_id = ?", Integer.class, bookingId);
    }

    private String refundReason() {
        return jdbc.queryForObject("select reason from refunds where booking_id = ?", String.class, bookingId);
    }

    private static void assertRsp(String expected, Map<String, String> response) {
        assertRsp(expected, response, null);
    }

    private static void assertRsp(String expected, Map<String, String> response, String message) {
        assertEquals(expected, response.get("RspCode"), message);
    }

    private static void assertError(ErrorCode expected, Executable action) {
        AppException e = assertThrows(AppException.class, action::run);
        assertEquals(expected, e.getErrorCode());
    }

    @FunctionalInterface
    private interface Executable {
        void run() throws Throwable;
    }
}
