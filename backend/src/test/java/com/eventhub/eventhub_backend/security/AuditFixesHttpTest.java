package com.eventhub.eventhub_backend.security;

import com.eventhub.eventhub_backend.auth.security.JwtService;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.event.entity.EventStatus;
import com.eventhub.eventhub_backend.event.repository.EventRepository;
import com.eventhub.eventhub_backend.event.service.EventService;
import com.eventhub.eventhub_backend.user.entity.Role;
import com.eventhub.eventhub_backend.user.entity.Status;
import com.eventhub.eventhub_backend.user.entity.User;
import com.eventhub.eventhub_backend.user.repository.UserRepository;
import com.eventhub.eventhub_backend.user.service.CurrentUserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Bốn lỗi tìm được khi tự kiểm tra ngày 28/12/2026. Gọi qua cổng HTTP thật vì MockMvc không chuyển lỗi sang /error,
 * cũng không chạy bước đọc X-Forwarded-For của Tomcat. Mỗi test dùng IP riêng để không ăn chung hạn mức.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuditFixesHttpTest {

    private static final String PASSWORD = "Correct-pass-1";

    @LocalServerPort int port;
    @Autowired UserRepository users;
    @Autowired EventRepository events;
    @Autowired EventService eventService;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired JwtService jwtService;
    @MockitoSpyBean CurrentUserService currentUserService;

    private final HttpClient http = HttpClient.newHttpClient();

    // 1. Sửa sự kiện trong lúc sự kiện bị hủy

    @Test
    void staleEditCannotBringCancelledEventBack() throws Exception {
        User admin = user(Role.ADMIN);
        Event event = publishedEvent(admin);
        cancelWhileNextRequestIsRunning(event);

        HttpResponse<String> response = call("PATCH", "/api/v1/events/" + event.getId(),
                "{\"title\":\"New title\"}", jwtService.generateToken(admin), "198.51.100.1");

        Event saved = events.findById(event.getId()).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(EventStatus.CANCELLED);
        assertThat(saved.getTitle()).isEqualTo("Original title");
        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(response.body()).contains("\"code\":1039");
    }

    @Test
    void consecutiveEditsStillWork() throws Exception {
        User admin = user(Role.ADMIN);
        Event event = publishedEvent(admin);
        String token = jwtService.generateToken(admin);

        for (String title : new String[]{"First", "Second"}) {
            assertThat(call("PATCH", "/api/v1/events/" + event.getId(), "{\"title\":\"" + title + "\"}", token, "198.51.100.1")
                    .statusCode()).isEqualTo(200);
        }
        assertThat(events.findById(event.getId()).orElseThrow().getTitle()).isEqualTo("Second");
    }

    // 2. Đăng nhập

    @Test
    void repeatedWrongPasswordsAreBlockedForThatIpOnly() throws Exception {
        User user = user(Role.CUSTOMER);
        for (int i = 0; i < 10; i++) {
            assertThat(login(user.getEmail(), "wrong-" + i, "198.51.100.20").statusCode()).isEqualTo(401);
        }

        assertThat(login(user.getEmail(), PASSWORD, "198.51.100.20").statusCode()).as("đúng mật khẩu nhưng đã hết lượt").isEqualTo(429);
        assertThat(login(user.getEmail().toUpperCase(), "x", "198.51.100.20").statusCode()).as("đổi hoa thường không né được").isEqualTo(429);
        assertThat(login(user.getEmail(), PASSWORD, "198.51.100.21").statusCode()).as("chủ tài khoản ở IP khác").isEqualTo(200);
    }

    @Test
    void guessingFromManyIpsIsLimitedPerAccount() throws Exception {
        User user = user(Role.CUSTOMER);
        int blocked = 0;
        for (int i = 0; i < 60; i++) {
            if (login(user.getEmail(), "wrong", "198.18.0." + (i + 1)).statusCode() == 429) {
                blocked++;
            }
        }
        assertThat(blocked).isEqualTo(10);
    }

    @Test
    void forgedForwardedForDoesNotResetTheLimit() throws Exception {
        User user = user(Role.CUSTOMER);
        HttpResponse<String> last = null;
        for (int i = 0; i < 11; i++) {
            // Client tự thêm IP giả bên trái; proxy nối IP thật vào bên phải.
            last = login(user.getEmail(), "wrong", "203.0.113." + (i + 1) + ", 198.51.100.22");
        }
        assertThat(last.statusCode()).isEqualTo(429);
    }

    @Test
    void unknownEmailAndWrongPasswordLookTheSame() throws Exception {
        HttpResponse<String> known = login(user(Role.CUSTOMER).getEmail(), "wrong", "198.51.100.23");
        HttpResponse<String> unknown = login("nobody-" + UUID.randomUUID() + "@probe.test", "wrong", "198.51.100.23");

        assertThat(unknown.statusCode()).isEqualTo(known.statusCode()).isEqualTo(401);
        assertThat(unknown.body()).isEqualTo(known.body());
    }

    // 3. EventMatch công khai

    @Test
    void anonymousMatchIsLimitedPerIp() throws Exception {
        String body = "{\"prompt\":\"workshop Da Nang\"}";
        for (int i = 0; i < 10; i++) {
            assertThat(call("POST", "/api/v1/events/match", body, null, "198.51.100.30").statusCode()).isEqualTo(200);
        }
        assertThat(call("POST", "/api/v1/events/match", body, null, "198.51.100.30").statusCode()).isEqualTo(429);
        assertThat(call("POST", "/api/v1/events/match", body, null, "198.51.100.31").statusCode()).isEqualTo(200);
    }

    // 4. Dữ liệu sai không được báo thành "chưa đăng nhập"

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/bookings?sort=nope", "/api/v1/events?sort=nope", "/api/v1/events/public?sort=nope",
            "/api/v1/events/my-events?sort=nope", "/api/v1/events/my-events?status=nope"})
    void invalidQueryIsBadRequest(String path) throws Exception {
        Role role = path.contains("/bookings") ? Role.CUSTOMER : Role.ADMIN;
        HttpResponse<String> response = call("GET", path, null, jwtService.generateToken(user(role)), "198.51.100.40");
        assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
    }

    @Test
    void malformedJsonIsBadRequest() throws Exception {
        String token = jwtService.generateToken(user(Role.CUSTOMER));
        HttpResponse<String> booking = call("POST", "/api/v1/bookings", "{not json", token, "198.51.100.41");
        HttpResponse<String> login = call("POST", "/api/v1/auth/login", "{not json", null, "198.51.100.41");

        assertThat(booking.statusCode()).isEqualTo(400);
        assertThat(booking.body()).contains("\"code\":1006");
        assertThat(login.statusCode()).isEqualTo(400);
    }

    @Test
    void missingLoginIsStillUnauthenticated() throws Exception {
        assertThat(call("GET", "/api/v1/bookings", null, null, "198.51.100.42").statusCode()).isEqualTo(401);
        assertThat(call("POST", "/api/v1/bookings", "{not json", null, "198.51.100.42").statusCode()).isEqualTo(401);
        assertThat(call("GET", "/error", null, null, "198.51.100.42").statusCode()).isEqualTo(401);
    }

    /** Request kế tiếp đã đọc sự kiện nhưng chưa lưu thì sự kiện bị hủy: đúng thứ tự gây ra lỗi. */
    private void cancelWhileNextRequestIsRunning(Event event) {
        AtomicBoolean cancelled = new AtomicBoolean();
        Mockito.doAnswer(invocation -> {
            if (cancelled.compareAndSet(false, true)) {
                eventService.cancelEvent(event.getId());
            }
            return Role.ADMIN;
        }).when(currentUserService).getCurrentUserRole();
    }

    private HttpResponse<String> login(String email, String password, String forwardedFor) throws Exception {
        return call("POST", "/api/v1/auth/login",
                "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}", null, forwardedFor);
    }

    private HttpResponse<String> call(String method, String path, String body, String token, String forwardedFor) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Content-Type", "application/json")
                .header("X-Forwarded-For", forwardedFor)
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private User user(Role role) {
        return users.save(User.builder().email(UUID.randomUUID() + "@probe.test").password(passwordEncoder.encode(PASSWORD))
                .fullName("Probe").role(role).status(Status.ACTIVE).build());
    }

    private Event publishedEvent(User organizer) {
        return events.save(Event.builder().title("Original title").description("D").location("L")
                .startAt(Instant.now().plus(Duration.ofDays(9))).endAt(Instant.now().plus(Duration.ofDays(10)))
                .status(EventStatus.PUBLISHED).organizer(organizer).build());
    }
}
