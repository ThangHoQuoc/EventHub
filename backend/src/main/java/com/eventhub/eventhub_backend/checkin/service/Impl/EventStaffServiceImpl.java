package com.eventhub.eventhub_backend.checkin.service.Impl;

import com.eventhub.eventhub_backend.checkin.dto.request.InviteStaffRequest;
import com.eventhub.eventhub_backend.checkin.dto.response.EventStaffResponse;
import com.eventhub.eventhub_backend.checkin.entity.EventStaff;
import com.eventhub.eventhub_backend.checkin.entity.EventStaffStatus;
import com.eventhub.eventhub_backend.checkin.repository.EventStaffRepository;
import com.eventhub.eventhub_backend.checkin.service.CheckInAccessService;
import com.eventhub.eventhub_backend.checkin.service.EventStaffService;
import com.eventhub.eventhub_backend.common.exception.AppException;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.event.repository.EventRepository;
import com.eventhub.eventhub_backend.notification.service.EmailService;
import com.eventhub.eventhub_backend.user.entity.User;
import com.eventhub.eventhub_backend.user.repository.UserRepository;
import com.eventhub.eventhub_backend.user.service.CurrentUserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * Nhân viên soát vé theo sự kiện (mục 3.3).
 *
 * <p>Organizer mời bằng email; link trong email mang token ngẫu nhiên 256 bit (DB chỉ giữ SHA-256 của token).
 * Người nhận phải đăng nhập bằng đúng email được mời rồi mới chấp nhận được, nên lộ link cũng không ai khác
 * dùng được. Thu hồi có hiệu lực ngay ở lượt quét kế tiếp.
 */
@Slf4j
@Service
public class EventStaffServiceImpl implements EventStaffService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final EventStaffRepository staffRepository;
    private final EventRepository eventRepository;
    private final UserRepository userRepository;
    private final CurrentUserService currentUserService;
    private final CheckInAccessService accessService;
    private final EmailService emailService;
    private final Duration inviteTtl;
    private final String frontendUrl;

    public EventStaffServiceImpl(EventStaffRepository staffRepository,
                                 EventRepository eventRepository,
                                 UserRepository userRepository,
                                 CurrentUserService currentUserService,
                                 CheckInAccessService accessService,
                                 EmailService emailService,
                                 @Value("${eventhub.check-in.invite-ttl:P7D}") Duration inviteTtl,
                                 @Value("${app.frontend.url:http://localhost:5173}") String frontendUrl) {
        this.staffRepository = staffRepository;
        this.eventRepository = eventRepository;
        this.userRepository = userRepository;
        this.currentUserService = currentUserService;
        this.accessService = accessService;
        this.emailService = emailService;
        this.inviteTtl = inviteTtl;
        this.frontendUrl = frontendUrl;
    }

    @Override
    @Transactional(readOnly = true)
    public List<EventStaffResponse> listStaff(String eventId) {
        Event event = findEvent(eventId);
        accessService.requireManageAccess(event);
        return staffRepository.findByEventIdOrderByCreatedAtAsc(eventId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    @Transactional
    public EventStaffResponse invite(String eventId, InviteStaffRequest request) {
        if (request == null || !StringUtils.hasText(request.getEmail())) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
        Event event = findEvent(eventId);
        accessService.requireManageAccess(event);
        String email = request.getEmail().trim().toLowerCase(Locale.ROOT);
        if (event.getOrganizer() != null && email.equalsIgnoreCase(event.getOrganizer().getEmail())) {
            throw new AppException(ErrorCode.INVALID_REQUEST); // organizer đã có quyền quét
        }

        EventStaff staff = staffRepository.findByEventIdAndEmail(eventId, email).orElse(null);
        if (staff != null && staff.getStatus() == EventStaffStatus.ACTIVE) {
            return toResponse(staff);
        }

        String token = newToken();
        Instant expiresAt = Instant.now().plus(inviteTtl);
        User inviter = userRepository.getReferenceById(currentUserService.getCurrentUserId());
        if (staff == null) {
            staff = EventStaff.builder().event(event).email(email).build();
        }
        staff.setStatus(EventStaffStatus.INVITED);
        staff.setUser(null);
        staff.setInviteTokenHash(sha256(token));
        staff.setInviteExpiresAt(expiresAt);
        staff.setInvitedBy(inviter);
        staff.setAcceptedAt(null);
        staff.setRevokedAt(null);
        staff = staffRepository.save(staff);

        String inviterName = userRepository.findById(inviter.getId()).map(User::getFullName).orElse("Ban tổ chức");
        emailService.sendStaffInviteEmail(email, event.getTitle(), inviterName,
                frontendUrl + "/staff-invite/" + token, expiresAt);
        return toResponse(staff);
    }

    @Override
    @Transactional
    public EventStaffResponse revoke(String eventId, String staffId) {
        Event event = findEvent(eventId);
        accessService.requireManageAccess(event);
        EventStaff staff = staffRepository.findById(staffId)
                .filter(s -> eventId.equals(s.getEvent().getId()))
                .orElseThrow(() -> new AppException(ErrorCode.INVALID_REQUEST));
        staff.setStatus(EventStaffStatus.REVOKED);
        staff.setRevokedAt(Instant.now());
        staff.setInviteTokenHash(null);
        staff.setInviteExpiresAt(null);
        return toResponse(staffRepository.save(staff));
    }

    @Override
    @Transactional
    public EventStaffResponse accept(String token) {
        if (!StringUtils.hasText(token)) {
            throw new AppException(ErrorCode.STAFF_INVITE_INVALID);
        }
        EventStaff staff = staffRepository.findByInviteTokenHash(sha256(token.trim()))
                .filter(s -> s.getStatus() == EventStaffStatus.INVITED)
                .filter(s -> s.getInviteExpiresAt() != null && s.getInviteExpiresAt().isAfter(Instant.now()))
                .orElseThrow(() -> new AppException(ErrorCode.STAFF_INVITE_INVALID));

        User user = userRepository.findById(currentUserService.getCurrentUserId())
                .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        if (!staff.getEmail().equalsIgnoreCase(user.getEmail())) {
            throw new AppException(ErrorCode.STAFF_INVITE_EMAIL_MISMATCH);
        }

        staff.setUser(user);
        staff.setStatus(EventStaffStatus.ACTIVE);
        staff.setAcceptedAt(Instant.now());
        staff.setInviteTokenHash(null); // link chỉ dùng được một lần
        staff.setInviteExpiresAt(null);
        return toResponse(staffRepository.save(staff));
    }

    private Event findEvent(String eventId) {
        return eventRepository.findById(eventId)
                .orElseThrow(() -> new AppException(ErrorCode.EVENT_NOT_FOUND));
    }

    private EventStaffResponse toResponse(EventStaff staff) {
        return EventStaffResponse.builder()
                .id(staff.getId())
                .eventId(staff.getEvent().getId())
                .eventTitle(staff.getEvent().getTitle())
                .email(staff.getEmail())
                .fullName(staff.getUser() != null ? staff.getUser().getFullName() : null)
                .status(staff.getStatus())
                .invitedAt(staff.getUpdatedAt() != null ? staff.getUpdatedAt() : staff.getCreatedAt())
                .inviteExpiresAt(staff.getInviteExpiresAt())
                .acceptedAt(staff.getAcceptedAt())
                .build();
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
