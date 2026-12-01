package com.eventhub.eventhub_backend.checkin;

import com.eventhub.eventhub_backend.auth.security.JwtService;
import com.eventhub.eventhub_backend.booking.entity.Booking;
import com.eventhub.eventhub_backend.booking.entity.BookingItem;
import com.eventhub.eventhub_backend.booking.entity.BookingStatus;
import com.eventhub.eventhub_backend.config.BookingScheduler;
import com.eventhub.eventhub_backend.config.EventScheduler;
import com.eventhub.eventhub_backend.config.WaitlistScheduler;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.event.entity.EventStatus;
import com.eventhub.eventhub_backend.notification.service.EmailService;
import com.eventhub.eventhub_backend.support.EnabledIfPostgresAvailable;
import com.eventhub.eventhub_backend.support.PostgresTestDatabase;
import com.eventhub.eventhub_backend.ticket.entity.TicketType;
import com.eventhub.eventhub_backend.ticketing.entity.Ticket;
import com.eventhub.eventhub_backend.ticketing.entity.TicketStatus;
import com.eventhub.eventhub_backend.ticketing.security.TicketCodes;
import com.eventhub.eventhub_backend.ticketing.security.TicketQrSigner;
import com.eventhub.eventhub_backend.user.entity.Role;
import com.eventhub.eventhub_backend.user.entity.Status;
import com.eventhub.eventhub_backend.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Giai đoạn 3 (3.1–3.3) qua HTTP thật, JWT thật, PostgreSQL thật:
 * QR ký HMAC, check-in theo sự kiện và giờ mở cổng, nhân viên soát vé theo sự kiện, hoàn tác 5 phút.
 */
@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.jpa.show-sql=false",
        "spring.datasource.driver-class-name=org.postgresql.Driver",
        "spring.datasource.hikari.maximum-pool-size=12",
        "spring.datasource.hikari.connection-init-sql=SET lock_timeout = '8s'",
        "jwt.secret=check-in-flow-test-only-not-a-real-secret-0123456789abcdef",
        "jwt.expiration=3600000"
})
@AutoConfigureMockMvc
@EnabledIfPostgresAvailable
@Timeout(90)
class CheckInFlowTest {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        PostgresTestDatabase.Connection db = PostgresTestDatabase.get();
        registry.add("spring.datasource.url", db::url);
        registry.add("spring.datasource.username", db::username);
        registry.add("spring.datasource.password", db::password);
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired EntityManager em;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtService jwt;
    @Autowired TicketQrSigner signer;
    @MockitoBean EmailService emailService;
    @MockitoBean BookingScheduler bookingScheduler;
    @MockitoBean EventScheduler eventScheduler;
    @MockitoBean WaitlistScheduler waitlistScheduler;

    private TransactionTemplate tx;
    private final List<String> userIds = new ArrayList<>();
    private final List<String> eventIds = new ArrayList<>();
    private User organizer, customer, staff, outsider;
    private Event open, other, future, cancelled;
    private Ticket openTicket, secondOpenTicket, otherTicket, futureTicket, cancelledEventTicket;

    @BeforeEach
    void fixture() {
        tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            organizer = user("Organizer Gate", Role.ORGANIZER);
            customer = user("Khach Mua Ve", Role.CUSTOMER);
            staff = user("Nhan Vien Soat Ve", Role.CUSTOMER);
            outsider = user("Nguoi Ngoai", Role.CUSTOMER);
            Instant now = Instant.now();
            open = event("Open gate", organizer, now.plusSeconds(3600), now.plusSeconds(5 * 3600), EventStatus.PUBLISHED);
            other = event("Other event", organizer, now.plusSeconds(1800), now.plusSeconds(4 * 3600), EventStatus.PUBLISHED);
            future = event("Next week", organizer, now.plusSeconds(7 * 86400), now.plusSeconds(7 * 86400 + 7200), EventStatus.PUBLISHED);
            cancelled = event("Cancelled", organizer, now.plusSeconds(3600), now.plusSeconds(7200), EventStatus.CANCELLED);
            List<Ticket> openTickets = tickets(open, 2);
            openTicket = openTickets.get(0);
            secondOpenTicket = openTickets.get(1);
            otherTicket = tickets(other, 1).getFirst();
            futureTicket = tickets(future, 1).getFirst();
            cancelledEventTicket = tickets(cancelled, 1).getFirst();
            em.flush();
        });
    }

    @AfterEach
    void cleanup() {
        tx.executeWithoutResult(status -> {
            for (String eventId : eventIds) {
                String bookingsOfEvent = "select bi.booking_id from booking_items bi join ticket_types tt on tt.id = bi.ticket_type_id where tt.event_id = ?";
                jdbc.update("delete from check_in_logs where event_id = ?", eventId);
                jdbc.update("delete from event_staff where event_id = ?", eventId);
                List<String> bookingIds = jdbc.queryForList(bookingsOfEvent, String.class, eventId);
                for (String bookingId : bookingIds) {
                    jdbc.update("delete from issued_tickets where booking_id = ?", bookingId);
                    jdbc.update("delete from booking_items where booking_id = ?", bookingId);
                    jdbc.update("delete from bookings where id = ?", bookingId);
                }
                jdbc.update("delete from ticket_types where event_id = ?", eventId);
                jdbc.update("delete from events where id = ?", eventId);
            }
            for (String userId : userIds) {
                jdbc.update("delete from users where id = ?", userId);
            }
        });
    }

    @Test
    void customerCanListAndOpenOwnTicketsOverHttp() throws Exception {
        // open-in-view tắt: danh sách vé phải đọc loại vé/sự kiện (lazy) trong transaction.
        JsonNode list = call(HttpMethod.GET, "/api/v1/tickets", customer, null, 200);
        assertTrue(list.at("/result/totalElements").asInt() >= 1);
        JsonNode one = call(HttpMethod.GET, "/api/v1/tickets/" + openTicket.getId(), customer, null, 200);
        assertEquals(openTicket.getId(), one.at("/result/id").asText());
        assertFalse(one.at("/result/qrPayload").asText().isBlank());
    }

    @Test
    void readEndpointsLoadLazyRelationsInsideTransaction() throws Exception {
        // open-in-view tắt: mọi API đọc phải tự mở transaction trước khi map quan hệ lazy sang DTO.
        String bookingId = openTicket.getBooking().getId();
        assertEquals(bookingId, call(HttpMethod.GET, "/api/v1/bookings/" + bookingId, customer, null, 200).at("/result/id").asText());
        assertTrue(call(HttpMethod.GET, "/api/v1/bookings", customer, null, 200).at("/result/totalElements").asInt() >= 1);
        call(HttpMethod.GET, "/api/v1/me/waitlist", customer, null, 200);
        call(HttpMethod.GET, "/api/v1/me/waitlist-offers", customer, null, 200);
        assertEquals(open.getId(), call(HttpMethod.GET, "/api/v1/events/" + open.getId(), organizer, null, 200).at("/result/id").asText());
        assertTrue(call(HttpMethod.GET, "/api/v1/events/my-events", organizer, null, 200).at("/result/totalElements").asInt() >= 1);
        assertTrue(call(HttpMethod.GET, "/api/v1/events/my-events?keyword=open", organizer, null, 200).at("/result/totalElements").asInt() >= 1);
        call(HttpMethod.GET, "/api/v1/events", customer, null, 200);
    }

    @Test
    void metricsAreAdminOnlyHealthIsPublicAndEveryResponseCarriesRequestId() throws Exception {
        call(HttpMethod.GET, "/actuator/metrics", customer, null, 403);
        call(HttpMethod.GET, "/actuator/metrics/eventhub.booking.created", organizer, null, 403);
        MvcResult health = mvc.perform(request(HttpMethod.GET, "/actuator/health")).andReturn();
        assertEquals(200, health.getResponse().getStatus());
        assertTrue(health.getResponse().getHeader("X-Request-Id").matches("[0-9a-f]{32}"));
    }

    @Test
    void qrScanSucceedsOnceThenReportsWhoAndWhenItWasUsed() throws Exception {
        JsonNode ok = scanQr(organizer, open, qrOf(openTicket));
        assertEquals("OK", ok.at("/result/result").asText());
        assertEquals("Khach Mua Ve", ok.at("/result/customerName").asText());
        assertFalse(ok.at("/result/undoableUntil").isMissingNode());

        JsonNode again = scanQr(organizer, open, qrOf(openTicket));
        assertEquals("ALREADY_USED", again.at("/result/result").asText());
        assertEquals("Organizer Gate", again.at("/result/checkedInByName").asText());
        assertEquals(ok.at("/result/checkedInAt").asText(), again.at("/result/checkedInAt").asText());
        assertEquals(2, logCount(openTicket), "Mọi lượt quét, kể cả bị từ chối, đều có dòng log");
    }

    @Test
    void tamperedQrAndQrReplacedByReissueAreRejected() throws Exception {
        String qr = qrOf(openTicket);
        char last = qr.charAt(qr.length() - 1);
        String tampered = qr.substring(0, qr.length() - 1) + (last == 'A' ? 'B' : 'A');
        assertEquals("INVALID_QR", scanQr(organizer, open, tampered).at("/result/result").asText());
        assertEquals("INVALID_QR", scanQr(organizer, open, "EVENTHUB|TICKET|EVH-" + openTicket.getBooking().getId() + "-1")
                .at("/result/result").asText(), "QR kiểu cũ đoán được phải bị từ chối");

        JsonNode reissued = call(HttpMethod.POST, "/api/v1/tickets/" + openTicket.getId() + "/reissue-qr", customer, null, 200);
        String newQr = reissued.at("/result/qrPayload").asText();
        assertEquals(2, reissued.at("/result/qrVersion").asInt());
        assertNotEquals(qr, newQr);

        assertEquals("INVALID_QR", scanQr(organizer, open, qr).at("/result/result").asText(), "QR trước khi cấp lại hết hiệu lực");
        assertEquals("OK", scanQr(organizer, open, newQr).at("/result/result").asText());
        verify(emailService).sendSingleTicketEmail(any(), eq(newQr));
    }

    @Test
    void ticketOfAnotherEventIsRejectedAndStaysValid() throws Exception {
        JsonNode result = scanQr(organizer, open, qrOf(otherTicket));
        assertEquals("WRONG_EVENT", result.at("/result/result").asText());
        assertEquals("Other event", result.at("/result/ticketEventTitle").asText());
        assertTrue(result.at("/result/customerName").isMissingNode() || result.at("/result/customerName").isNull(),
                "Vé sự kiện khác: không lộ tên người mua");
        assertEquals(TicketStatus.VALID.name(), ticketStatus(otherTicket));

        JsonNode byCode = scan(organizer, open, Map.of("ticketCode", otherTicket.getTicketCode()));
        assertEquals("WRONG_EVENT", byCode.at("/result/result").asText());
        assertEquals(TicketStatus.VALID.name(), ticketStatus(otherTicket));
    }

    @Test
    void gateOpensOnlyNearStartAndOnlyForPublishedEvents() throws Exception {
        JsonNode early = scanQr(organizer, future, qrOf(futureTicket));
        assertEquals("TOO_EARLY", early.at("/result/result").asText());
        assertFalse(early.at("/result/opensAt").isNull());
        assertEquals("EVENT_CLOSED", scanQr(organizer, cancelled, qrOf(cancelledEventTicket)).at("/result/result").asText());
        assertEquals(TicketStatus.VALID.name(), ticketStatus(futureTicket));
        assertEquals(TicketStatus.VALID.name(), ticketStatus(cancelledEventTicket));
    }

    @Test
    void manualEntryAcceptsShortCodeTypedWithSpacesAndDashes() throws Exception {
        String shortCode = openTicket.getShortCode();
        String typed = (shortCode.substring(0, 5) + "-" + shortCode.substring(5)).toLowerCase(Locale.ROOT);
        assertEquals("OK", scan(organizer, open, Map.of("ticketCode", typed)).at("/result/result").asText());
        assertEquals("NOT_FOUND", scan(organizer, open, Map.of("ticketCode", "ZZZZZZZZZZ")).at("/result/result").asText());
    }

    @Test
    void invitedStaffCanOnlyScanTheirEventAndCannotEditIt() throws Exception {
        // Chưa được mời: không quét được.
        call(HttpMethod.POST, "/api/v1/check-in/scan", staff, Map.of("eventId", open.getId(), "qrPayload", qrOf(openTicket)), 403);

        JsonNode invite = call(HttpMethod.POST, "/api/v1/organizer/events/" + open.getId() + "/staff", organizer,
                Map.of("email", staff.getEmail().toUpperCase(Locale.ROOT)), 200);
        assertEquals("INVITED", invite.at("/result/status").asText());
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(emailService).sendStaffInviteEmail(eq(staff.getEmail()), eq("Open gate"), eq("Organizer Gate"), link.capture(), any());
        String token = link.getValue().substring(link.getValue().lastIndexOf('/') + 1);

        // Người khác cầm được link cũng không nhận được lời mời.
        JsonNode mismatch = call(HttpMethod.POST, "/api/v1/check-in/invites/accept", outsider, Map.of("token", token), 403);
        assertEquals(1024, mismatch.at("/code").asInt());
        JsonNode accepted = call(HttpMethod.POST, "/api/v1/check-in/invites/accept", staff, Map.of("token", token), 200);
        assertEquals("ACTIVE", accepted.at("/result/status").asText());
        assertEquals(1023, call(HttpMethod.POST, "/api/v1/check-in/invites/accept", staff, Map.of("token", token), 400)
                .at("/code").asInt(), "Link chỉ dùng được một lần");

        JsonNode events = call(HttpMethod.GET, "/api/v1/check-in/events", staff, null, 200);
        assertEquals(1, events.at("/result").size());
        assertEquals("STAFF", events.at("/result/0/access").asText());

        assertEquals("OK", scanQr(staff, open, qrOf(openTicket)).at("/result/result").asText());
        // Chỉ có quyền quét: sửa sự kiện, mời người khác, quét sự kiện khác đều 403.
        call(HttpMethod.PATCH, "/api/v1/events/" + open.getId(), staff, Map.of("title", "Hacked"), 403);
        call(HttpMethod.POST, "/api/v1/organizer/events/" + open.getId() + "/staff", staff, Map.of("email", "x@example.test"), 403);
        call(HttpMethod.POST, "/api/v1/check-in/scan", staff, Map.of("eventId", other.getId(), "qrPayload", qrOf(otherTicket)), 403);

        // Hoàn tác lượt mình vừa quét, có lý do và có log.
        JsonNode undone = call(HttpMethod.POST, "/api/v1/check-in/tickets/" + openTicket.getId() + "/undo", staff,
                Map.of("eventId", open.getId(), "reason", "Quét nhầm vé của khách sau"), 200);
        assertEquals("UNDONE", undone.at("/result/result").asText());
        assertEquals(TicketStatus.VALID.name(), ticketStatus(openTicket));
        assertEquals(1, jdbc.queryForObject("select count(*) from check_in_logs where ticket_id = ? and action = 'UNDO' and note = ?",
                Integer.class, openTicket.getId(), "Quét nhầm vé của khách sau"));

        // Thu hồi: lượt quét kế tiếp bị chặn ngay.
        call(HttpMethod.DELETE, "/api/v1/organizer/events/" + open.getId() + "/staff/" + invite.at("/result/id").asText(), organizer, null, 200);
        call(HttpMethod.POST, "/api/v1/check-in/scan", staff, Map.of("eventId", open.getId(), "qrPayload", qrOf(openTicket)), 403);
    }

    @Test
    void undoIsLimitedToFiveMinutesAndStaffCannotUndoOthersScans() throws Exception {
        assertEquals("OK", scanQr(organizer, open, qrOf(openTicket)).at("/result/result").asText());
        assertEquals("OK", scanQr(organizer, open, qrOf(secondOpenTicket)).at("/result/result").asText());
        jdbc.update("update issued_tickets set checked_in_at = now() - interval '6 minutes' where id = ?", openTicket.getId());

        JsonNode expired = call(HttpMethod.POST, "/api/v1/check-in/tickets/" + openTicket.getId() + "/undo", organizer,
                Map.of("eventId", open.getId(), "reason", "Trễ"), 400);
        assertEquals(1022, expired.at("/code").asInt());
        assertEquals(TicketStatus.USED.name(), ticketStatus(openTicket));

        activateStaff(staff, open);
        call(HttpMethod.POST, "/api/v1/check-in/tickets/" + secondOpenTicket.getId() + "/undo", staff,
                Map.of("eventId", open.getId(), "reason", "Không phải lượt của tôi"), 403);
        call(HttpMethod.POST, "/api/v1/check-in/tickets/" + secondOpenTicket.getId() + "/undo", organizer,
                Map.of("eventId", open.getId(), "reason", "Organizer sửa giúp"), 200);
        assertEquals(TicketStatus.VALID.name(), ticketStatus(secondOpenTicket));
    }

    @Test
    void parallelScannersAdmitTheTicketExactlyOnce() throws Exception {
        String qr = qrOf(openTicket);
        int scanners = 8;
        ExecutorService pool = Executors.newFixedThreadPool(scanners);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<String>> results = new ArrayList<>();
            for (int i = 0; i < scanners; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return scanQr(organizer, open, qr).at("/result/result").asText();
                }));
            }
            start.countDown();
            Map<String, Integer> counts = new HashMap<>();
            for (Future<String> result : results) {
                counts.merge(result.get(30, TimeUnit.SECONDS), 1, Integer::sum);
            }
            assertEquals(Map.of("OK", 1, "ALREADY_USED", scanners - 1), counts);
        } finally {
            pool.shutdownNow();
        }
    }

    // ---------------------------------------------------------------- helpers

    private JsonNode scanQr(User actor, Event event, String qr) throws Exception {
        return scan(actor, event, Map.of("qrPayload", qr));
    }

    private JsonNode scan(User actor, Event event, Map<String, String> input) throws Exception {
        Map<String, String> body = new HashMap<>(input);
        body.put("eventId", event.getId());
        return call(HttpMethod.POST, "/api/v1/check-in/scan", actor, body, 200);
    }

    private JsonNode call(HttpMethod method, String path, User actor, Object body, int expectedStatus) throws Exception {
        var builder = request(method, path).header("Authorization", "Bearer " + jwt.generateToken(actor));
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        MvcResult result = mvc.perform(builder).andReturn();
        String content = result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(expectedStatus, result.getResponse().getStatus(), () -> method + " " + path + " -> " + content);
        return content.isBlank() ? json.createObjectNode() : json.readTree(content);
    }

    private String qrOf(Ticket ticket) {
        Integer version = jdbc.queryForObject("select qr_version from issued_tickets where id = ?", Integer.class, ticket.getId());
        return signer.sign(ticket.getId(), ticket.getTicketType().getEvent().getId(), version);
    }

    private String ticketStatus(Ticket ticket) {
        return jdbc.queryForObject("select status from issued_tickets where id = ?", String.class, ticket.getId());
    }

    private int logCount(Ticket ticket) {
        return jdbc.queryForObject("select count(*) from check_in_logs where ticket_id = ?", Integer.class, ticket.getId());
    }

    private void activateStaff(User user, Event event) {
        jdbc.update("insert into event_staff (id, event_id, email, user_id, status, invited_by, accepted_at, created_at, updated_at) "
                        + "values (?, ?, ?, ?, 'ACTIVE', ?, now(), now(), now())",
                UUID.randomUUID().toString(), event.getId(), user.getEmail(), user.getId(), organizer.getId());
    }

    private User user(String name, Role role) {
        User user = User.builder().email(UUID.randomUUID() + "@example.test")
                .password("test-only-hash").fullName(name).role(role).status(Status.ACTIVE).build();
        em.persist(user);
        userIds.add(user.getId());
        return user;
    }

    private Event event(String title, User owner, Instant startAt, Instant endAt, EventStatus status) {
        Event event = Event.builder().title(title).location("Gate test").startAt(startAt).endAt(endAt)
                .status(status).organizer(owner).build();
        em.persist(event);
        eventIds.add(event.getId());
        return event;
    }

    private List<Ticket> tickets(Event event, int count) {
        TicketType type = TicketType.builder().name("GA " + event.getTitle()).price(BigDecimal.TEN)
                .quantity(100).soldQuantity(count).event(event).build();
        em.persist(type);
        Booking booking = Booking.builder().customer(customer).status(BookingStatus.CONFIRMED)
                .holdExpiresAt(Instant.now().plusSeconds(900)).totalAmount(BigDecimal.TEN.multiply(BigDecimal.valueOf(count))).build();
        booking.setItems(List.of(BookingItem.builder().booking(booking).ticketType(type).quantity(count)
                .unitPrice(BigDecimal.TEN).subtotal(BigDecimal.TEN.multiply(BigDecimal.valueOf(count))).build()));
        em.persist(booking);
        List<Ticket> tickets = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String code = TicketCodes.newCode();
            Ticket ticket = Ticket.builder().booking(booking).ticketType(type).customer(customer)
                    .ticketCode(code).shortCode(TicketCodes.shortCode(code)).qrVersion(1).status(TicketStatus.VALID).build();
            em.persist(ticket);
            tickets.add(ticket);
        }
        return tickets;
    }
}
