package com.eventhub.eventhub_backend.checkin.service.Impl;

import com.eventhub.eventhub_backend.checkin.dto.request.CheckInRequest;
import com.eventhub.eventhub_backend.checkin.dto.request.UndoCheckInRequest;
import com.eventhub.eventhub_backend.checkin.dto.response.CheckInEventResponse;
import com.eventhub.eventhub_backend.checkin.dto.response.CheckInResponse;
import com.eventhub.eventhub_backend.checkin.entity.*;
import com.eventhub.eventhub_backend.checkin.repository.CheckInLogRepository;
import com.eventhub.eventhub_backend.checkin.repository.EventStaffRepository;
import com.eventhub.eventhub_backend.checkin.service.CheckInAccessService;
import com.eventhub.eventhub_backend.checkin.service.CheckInAccessService.Access;
import com.eventhub.eventhub_backend.checkin.service.CheckInService;
import com.eventhub.eventhub_backend.common.exception.AppException;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.event.entity.EventStatus;
import com.eventhub.eventhub_backend.event.repository.EventRepository;
import com.eventhub.eventhub_backend.ticketing.entity.Ticket;
import com.eventhub.eventhub_backend.ticketing.entity.TicketStatus;
import com.eventhub.eventhub_backend.ticketing.repository.TicketRepository;
import com.eventhub.eventhub_backend.ticketing.security.TicketCodes;
import com.eventhub.eventhub_backend.ticketing.security.TicketQrSigner;
import com.eventhub.eventhub_backend.ticketing.security.TicketQrSigner.SignedTicketQr;
import com.eventhub.eventhub_backend.user.entity.Role;
import com.eventhub.eventhub_backend.user.entity.User;
import com.eventhub.eventhub_backend.user.repository.UserRepository;
import com.eventhub.eventhub_backend.user.service.CurrentUserService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Check-in tại cổng (mục 3.2).
 *
 * <p>Mỗi lượt quét gắn với một sự kiện cụ thể và chỉ mở từ {@code startAt - opensBefore} đến {@code endAt}
 * khi sự kiện còn PUBLISHED. Vé bị khóa dòng (SELECT ... FOR UPDATE) trước khi đổi trạng thái, nên hai
 * máy quét cùng lúc một vé thì đúng một máy nhận OK, máy kia nhận ALREADY_USED. Mọi lượt quét, kể cả bị
 * từ chối, đều được ghi vào {@code check_in_logs}.
 */
@Service
public class CheckInServiceImpl implements CheckInService {

    private final TicketRepository ticketRepository;
    private final EventRepository eventRepository;
    private final UserRepository userRepository;
    private final EventStaffRepository eventStaffRepository;
    private final CheckInLogRepository checkInLogRepository;
    private final CheckInAccessService accessService;
    private final CurrentUserService currentUserService;
    private final TicketQrSigner qrSigner;
    private final Duration opensBefore;
    private final Duration undoWindow;

    public CheckInServiceImpl(TicketRepository ticketRepository,
                              EventRepository eventRepository,
                              UserRepository userRepository,
                              EventStaffRepository eventStaffRepository,
                              CheckInLogRepository checkInLogRepository,
                              CheckInAccessService accessService,
                              CurrentUserService currentUserService,
                              TicketQrSigner qrSigner,
                              @Value("${eventhub.check-in.opens-before:PT3H}") Duration opensBefore,
                              @Value("${eventhub.check-in.undo-window:PT5M}") Duration undoWindow) {
        this.ticketRepository = ticketRepository;
        this.eventRepository = eventRepository;
        this.userRepository = userRepository;
        this.eventStaffRepository = eventStaffRepository;
        this.checkInLogRepository = checkInLogRepository;
        this.accessService = accessService;
        this.currentUserService = currentUserService;
        this.qrSigner = qrSigner;
        this.opensBefore = opensBefore;
        this.undoWindow = undoWindow;
    }

    @Override
    @Transactional
    public CheckInResponse scan(CheckInRequest request) {
        boolean byQr = request != null && StringUtils.hasText(request.getQrPayload());
        boolean byCode = request != null && StringUtils.hasText(request.getTicketCode());
        if (request == null || !StringUtils.hasText(request.getEventId()) || (!byQr && !byCode)) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }

        Event event = eventRepository.findById(request.getEventId())
                .orElseThrow(() -> new AppException(ErrorCode.EVENT_NOT_FOUND));
        accessService.requireScanAccess(event);
        User actor = userRepository.getReferenceById(currentUserService.getCurrentUserId());
        CheckInInputMethod method = byQr ? CheckInInputMethod.QR : CheckInInputMethod.CODE;
        // Cắt về micro giây như cột timestamp(6): giá trị trả về khớp với giá trị đọc lại từ DB.
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);

        CheckInResult windowResult = checkWindow(event, now);
        if (windowResult != null) {
            return record(event, null, actor, method, windowResult, null);
        }

        Lookup lookup = byQr ? findByQr(request.getQrPayload()) : findByCode(request.getTicketCode(), event.getId());
        Ticket ticket = lookup.ticket();
        if (ticket == null) {
            return record(event, null, actor, method, lookup.failure(), null);
        }

        Event ticketEvent = ticket.getTicketType().getEvent();
        if (!event.getId().equals(ticketEvent.getId())) {
            return record(event, ticket, actor, method, CheckInResult.WRONG_EVENT, null);
        }
        if (ticket.getStatus() == TicketStatus.CANCELLED) {
            return record(event, ticket, actor, method, CheckInResult.CANCELLED, null);
        }
        if (ticket.getStatus() == TicketStatus.USED) {
            return record(event, ticket, actor, method, CheckInResult.ALREADY_USED, null);
        }

        ticket.setStatus(TicketStatus.USED);
        ticket.setCheckedInAt(now);
        ticket.setCheckedInBy(actor);
        ticketRepository.save(ticket);
        return record(event, ticket, actor, method, CheckInResult.OK, null);
    }

    @Override
    @Transactional
    public CheckInResponse undo(String ticketId, UndoCheckInRequest request) {
        if (request == null || !StringUtils.hasText(request.getEventId()) || !StringUtils.hasText(request.getReason())) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
        Event event = eventRepository.findById(request.getEventId())
                .orElseThrow(() -> new AppException(ErrorCode.EVENT_NOT_FOUND));
        Access access = accessService.requireScanAccess(event);
        String actorId = currentUserService.getCurrentUserId();

        Ticket ticket = ticketRepository.findByIdForUpdate(ticketId)
                .filter(t -> event.getId().equals(t.getTicketType().getEvent().getId()))
                .orElseThrow(() -> new AppException(ErrorCode.TICKET_NOT_FOUND));

        Instant now = Instant.now();
        if (ticket.getStatus() != TicketStatus.USED || ticket.getCheckedInAt() == null
                || now.isAfter(ticket.getCheckedInAt().plus(undoWindow))) {
            throw new AppException(ErrorCode.CHECK_IN_UNDO_NOT_ALLOWED);
        }
        // Nhân viên chỉ hoàn tác lượt do chính mình quét; organizer/admin hoàn tác được mọi lượt.
        if (access == Access.STAFF
                && (ticket.getCheckedInBy() == null || !actorId.equals(ticket.getCheckedInBy().getId()))) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }

        ticket.setStatus(TicketStatus.VALID);
        ticket.setCheckedInAt(null);
        ticket.setCheckedInBy(null);
        ticketRepository.save(ticket);

        User actor = userRepository.getReferenceById(actorId);
        return record(event, ticket, actor, CheckInInputMethod.MANUAL, CheckInResult.UNDONE, request.getReason().trim());
    }

    @Override
    @Transactional(readOnly = true)
    public List<CheckInEventResponse> myCheckInEvents() {
        String userId = currentUserService.getCurrentUserId();
        Role role = currentUserService.getCurrentUserRole();
        Instant now = Instant.now();

        Map<String, CheckInEventResponse> byId = new LinkedHashMap<>();
        List<Event> owned = role == Role.ADMIN
                ? eventRepository.findByStatus(EventStatus.PUBLISHED)
                : role == Role.ORGANIZER ? eventRepository.findByOrganizerIdAndStatus(userId, EventStatus.PUBLISHED) : List.of();
        String ownAccess = role == Role.ADMIN ? Access.ADMIN.name() : Access.OWNER.name();
        for (Event event : owned) {
            if (isOpenOrUpcoming(event, now)) {
                byId.put(event.getId(), toEventResponse(event, ownAccess));
            }
        }
        for (EventStaff staff : eventStaffRepository.findByUserIdAndStatus(userId, EventStaffStatus.ACTIVE)) {
            Event event = staff.getEvent();
            if (event.getStatus() == EventStatus.PUBLISHED && isOpenOrUpcoming(event, now)) {
                byId.putIfAbsent(event.getId(), toEventResponse(event, Access.STAFF.name()));
            }
        }
        List<CheckInEventResponse> result = new ArrayList<>(byId.values());
        result.sort(Comparator.comparing(CheckInEventResponse::getStartAt, Comparator.nullsLast(Comparator.naturalOrder())));
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public CheckInEventResponse eventSummary(String eventId) {
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new AppException(ErrorCode.EVENT_NOT_FOUND));
        Access access = accessService.requireScanAccess(event);
        return toEventResponse(event, access.name());
    }

    private CheckInResult checkWindow(Event event, Instant now) {
        if (event.getStatus() != EventStatus.PUBLISHED
                || (event.getEndAt() != null && now.isAfter(event.getEndAt()))) {
            return CheckInResult.EVENT_CLOSED;
        }
        Instant opensAt = opensAt(event);
        if (opensAt != null && now.isBefore(opensAt)) {
            return CheckInResult.TOO_EARLY;
        }
        return null;
    }

    private Lookup findByQr(String payload) {
        Optional<SignedTicketQr> signed = qrSigner.verify(payload);
        if (signed.isEmpty()) {
            return Lookup.failed(CheckInResult.INVALID_QR);
        }
        SignedTicketQr qr = signed.get();
        Optional<Ticket> ticket = ticketRepository.findByIdForUpdate(qr.ticketId());
        if (ticket.isEmpty()) {
            return Lookup.failed(CheckInResult.NOT_FOUND);
        }
        Ticket found = ticket.get();
        if (!qr.eventId().equals(found.getTicketType().getEvent().getId())
                || qr.version() != found.getQrVersion()) {
            // Chữ ký đúng nhưng là QR đã bị thay bằng bản cấp lại.
            return Lookup.failed(CheckInResult.INVALID_QR);
        }
        return new Lookup(found, null);
    }

    private Lookup findByCode(String rawCode, String eventId) {
        String code = TicketCodes.normalize(rawCode);
        if (code.isEmpty()) {
            return Lookup.failed(CheckInResult.NOT_FOUND);
        }
        if (code.length() == TicketCodes.SHORT_LENGTH) {
            List<Ticket> matches = ticketRepository.findByShortCodeAndTicketTypeEventId(code, eventId);
            if (matches.size() != 1) {
                return Lookup.failed(CheckInResult.NOT_FOUND);
            }
            return ticketRepository.findByIdForUpdate(matches.getFirst().getId())
                    .map(t -> new Lookup(t, null))
                    .orElse(Lookup.failed(CheckInResult.NOT_FOUND));
        }
        return ticketRepository.findByTicketCode(code)
                .map(t -> new Lookup(t, null))
                .orElse(Lookup.failed(CheckInResult.NOT_FOUND));
    }

    private CheckInResponse record(Event event, Ticket ticket, User actor, CheckInInputMethod method,
                                   CheckInResult result, String note) {
        checkInLogRepository.save(CheckInLog.builder()
                .event(event)
                .ticket(ticket)
                .actor(actor)
                .action(result == CheckInResult.UNDONE ? CheckInAction.UNDO : CheckInAction.SCAN)
                .result(result)
                .inputMethod(method)
                .note(note)
                .build());

        CheckInResponse.CheckInResponseBuilder response = CheckInResponse.builder()
                .result(result)
                .message(message(result))
                .eventId(event.getId())
                .opensAt(opensAt(event));
        if (ticket == null) {
            return response.build();
        }
        response.ticketId(ticket.getId()).ticketCode(ticket.getTicketCode());
        if (result == CheckInResult.WRONG_EVENT) {
            // Vé của sự kiện khác: chỉ nói vé thuộc sự kiện nào, không lộ thông tin người mua.
            return response.ticketEventTitle(ticket.getTicketType().getEvent().getTitle()).build();
        }
        response.ticketTypeName(ticket.getTicketType().getName())
                .customerName(ticket.getCustomer() != null ? ticket.getCustomer().getFullName() : null)
                .checkedInAt(ticket.getCheckedInAt())
                .checkedInByName(ticket.getCheckedInBy() != null ? ticket.getCheckedInBy().getFullName() : null);
        if (result == CheckInResult.OK) {
            response.undoableUntil(ticket.getCheckedInAt().plus(undoWindow));
        }
        return response.build();
    }

    private CheckInEventResponse toEventResponse(Event event, String access) {
        long valid = ticketRepository.countByTicketTypeEventIdAndStatus(event.getId(), TicketStatus.VALID);
        long used = ticketRepository.countByTicketTypeEventIdAndStatus(event.getId(), TicketStatus.USED);
        return CheckInEventResponse.builder()
                .id(event.getId())
                .title(event.getTitle())
                .location(event.getLocation())
                .startAt(event.getStartAt())
                .endAt(event.getEndAt())
                .opensAt(opensAt(event))
                .status(event.getStatus())
                .access(access)
                .issuedTickets(valid + used)
                .checkedInTickets(used)
                .build();
    }

    private boolean isOpenOrUpcoming(Event event, Instant now) {
        return event.getEndAt() == null || event.getEndAt().isAfter(now);
    }

    private Instant opensAt(Event event) {
        return event.getStartAt() != null ? event.getStartAt().minus(opensBefore) : null;
    }

    private static String message(CheckInResult result) {
        return switch (result) {
            case OK -> "Vé hợp lệ. Mời khách vào cổng.";
            case ALREADY_USED -> "Vé này đã được check-in trước đó.";
            case WRONG_EVENT -> "Vé không thuộc sự kiện đang soát.";
            case CANCELLED -> "Vé đã bị hủy hoặc đã hoàn tiền.";
            case NOT_FOUND -> "Không tìm thấy vé với mã này.";
            case INVALID_QR -> "QR không hợp lệ: bị sửa, giả, hoặc đã được cấp lại.";
            case TOO_EARLY -> "Chưa tới giờ mở cổng check-in.";
            case EVENT_CLOSED -> "Sự kiện không mở check-in (đã kết thúc, đã hủy hoặc chưa công bố).";
            case UNDONE -> "Đã hoàn tác check-in. Vé hợp lệ trở lại.";
        };
    }

    private record Lookup(Ticket ticket, CheckInResult failure) {
        static Lookup failed(CheckInResult result) {
            return new Lookup(null, result);
        }
    }
}
