package com.eventhub.eventhub_backend.booking;

import com.eventhub.eventhub_backend.booking.dto.request.BookingItemRequest;
import com.eventhub.eventhub_backend.booking.dto.request.CreateBookingRequest;
import com.eventhub.eventhub_backend.booking.dto.response.BookingResponse;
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
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

/** Mục 4.1 trên PostgreSQL thật: giới hạn vé/khách, 1 đơn chờ/sự kiện, tạm khóa, rate limit. */
@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.jpa.show-sql=false",
        "spring.datasource.driver-class-name=org.postgresql.Driver",
        "spring.datasource.hikari.maximum-pool-size=10",
        "spring.datasource.hikari.connection-init-sql=SET lock_timeout = '8s'",
        "jwt.secret=booking-limits-test-only-not-a-real-secret-0123456789abcdef",
        "jwt.expiration=3600000"
})
@EnabledIfPostgresAvailable
@Timeout(60)
class BookingLimitsTest {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        PostgresTestDatabase.Connection db = PostgresTestDatabase.get();
        registry.add("spring.datasource.url", db::url);
        registry.add("spring.datasource.username", db::username);
        registry.add("spring.datasource.password", db::password);
    }

    @Autowired EntityManager em;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired JdbcTemplate jdbc;
    @Autowired BookingService bookings;
    @MockitoBean CurrentUserService currentUser;
    @MockitoBean EmailService emailService;
    @MockitoBean BookingScheduler bookingScheduler;
    @MockitoBean EventScheduler eventScheduler;
    @MockitoBean WaitlistScheduler waitlistScheduler;

    private TransactionTemplate tx;
    private String userId;
    private String eventId;
    private String paidTypeId;
    private String freeTypeId;

    @BeforeEach
    void fixture() {
        tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            User user = User.builder().email(UUID.randomUUID() + "@example.test")
                    .password("test-only-hash").fullName("Limits fixture")
                    .role(Role.CUSTOMER).status(Status.ACTIVE).build();
            em.persist(user);
            Event event = Event.builder().title("Limits event").location("Test location")
                    .startAt(Instant.now().plusSeconds(3600)).endAt(Instant.now().plusSeconds(7200))
                    .status(EventStatus.PUBLISHED).organizer(user).maxTicketsPerCustomer(4).build();
            em.persist(event);
            TicketType paid = TicketType.builder().name("Paid").price(BigDecimal.TEN)
                    .quantity(100).soldQuantity(0).event(event).build();
            TicketType free = TicketType.builder().name("Free").price(BigDecimal.ZERO)
                    .quantity(100).soldQuantity(0).event(event).build();
            em.persist(paid);
            em.persist(free);
            em.flush();
            userId = user.getId(); eventId = event.getId();
            paidTypeId = paid.getId(); freeTypeId = free.getId();
        });
        when(currentUser.getCurrentUserId()).thenReturn(userId);
        when(currentUser.getCurrentUserRole()).thenReturn(Role.CUSTOMER);
    }

    @AfterEach
    void cleanup() {
        tx.executeWithoutResult(status -> {
            String ofCustomer = "select id from bookings where customer_id = ?";
            jdbc.update("delete from issued_tickets where booking_id in (" + ofCustomer + ")", userId);
            jdbc.update("delete from booking_items where booking_id in (" + ofCustomer + ")", userId);
            jdbc.update("delete from bookings where customer_id = ?", userId);
            jdbc.update("delete from ticket_types where event_id = ?", eventId);
            jdbc.update("delete from events where id = ?", eventId);
            jdbc.update("delete from users where id = ?", userId);
        });
    }

    @Test
    void customerCannotHoldMoreThanEventLimitAndOnlyOnePendingOrder() {
        assertError(ErrorCode.TICKET_LIMIT_EXCEEDED, () -> book(paidTypeId, 5));
        assertEquals(0, sold(paidTypeId), "Bị từ chối thì không giữ chỗ nào");

        BookingResponse first = book(paidTypeId, 3);
        assertEquals(BookingStatus.PENDING_PAYMENT, first.getStatus());
        assertError(ErrorCode.PENDING_BOOKING_EXISTS, () -> book(paidTypeId, 1));

        jdbc.update("update bookings set status = 'CONFIRMED' where id = ?", first.getId()); // đã thanh toán
        assertError(ErrorCode.TICKET_LIMIT_EXCEEDED, () -> book(freeTypeId, 2));
        assertEquals(BookingStatus.CONFIRMED, book(freeTypeId, 1).getStatus(), "3 + 1 = đúng giới hạn 4");
        assertError(ErrorCode.TICKET_LIMIT_EXCEEDED, () -> book(freeTypeId, 1));
    }

    @Test
    void cancelledBookingsDoNotCountTowardsTheLimit() {
        BookingResponse pending = book(paidTypeId, 4);
        bookings.cancelBooking(pending.getId());
        assertEquals(BookingStatus.PENDING_PAYMENT, book(paidTypeId, 4).getStatus());
    }

    @Test
    void parallelRequestsFromOneCustomerNeverExceedTheLimit() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        try {
            for (int i = 0; i < 8; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    try {
                        book(freeTypeId, 1);
                        return true;
                    } catch (AppException e) {
                        assertEquals(ErrorCode.TICKET_LIMIT_EXCEEDED, e.getErrorCode());
                        return false;
                    }
                }));
            }
            start.countDown();
            int ok = 0;
            for (Future<Boolean> r : results) if (r.get(30, TimeUnit.SECONDS)) ok++;
            assertEquals(4, ok);
        } finally {
            pool.shutdownNow();
        }
        assertEquals(4, sold(freeTypeId));
        assertEquals(4, jdbc.queryForObject("select count(*) from issued_tickets t join bookings b on b.id = t.booking_id where b.customer_id = ?",
                Integer.class, userId));
    }

    @Test
    void customerWhoLetThreeOrdersExpireTodayIsTemporarilyBlocked() {
        for (int i = 0; i < 3; i++) {
            BookingResponse b = book(paidTypeId, 1);
            jdbc.update("update bookings set hold_expires_at = ? where id = ?", Timestamp.from(Instant.now().minusSeconds(60)), b.getId());
            assertEquals(1, bookings.expirePendingBookings(Instant.now()));
        }
        assertError(ErrorCode.BOOKING_TEMPORARILY_BLOCKED, () -> book(paidTypeId, 1));

        jdbc.update("update bookings set hold_expires_at = ? where id = (select id from bookings where customer_id = ? and status = 'EXPIRED' limit 1)",
                Timestamp.from(Instant.now().minusSeconds(25 * 3600)), userId);
        assertEquals(BookingStatus.PENDING_PAYMENT, book(paidTypeId, 1).getStatus(), "Đơn hết hạn hơn 24 giờ trước không còn tính");
    }

    @Test
    void bookingCreationIsRateLimitedPerCustomer() {
        // Mặc định 10 lần/phút; mã loại vé sai vẫn tính lượt vì rate limit chạy trước mọi truy vấn.
        for (int i = 0; i < 10; i++) {
            assertError(ErrorCode.TICKET_TYPE_NOT_FOUND, () -> book("missing-" + UUID.randomUUID(), 1));
        }
        AppException e = assertThrows(AppException.class, () -> book(paidTypeId, 1));
        assertEquals(ErrorCode.TOO_MANY_REQUESTS, e.getErrorCode());
        assertEquals(429, e.getErrorCode().getHttpStatus().value());
    }

    private BookingResponse book(String ticketTypeId, int quantity) {
        return bookings.createBooking(CreateBookingRequest.builder()
                .items(List.of(BookingItemRequest.builder().ticketTypeId(ticketTypeId).quantity(quantity).build()))
                .build());
    }

    private int sold(String ticketTypeId) {
        return jdbc.queryForObject("select sold_quantity from ticket_types where id = ?", Integer.class, ticketTypeId);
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
