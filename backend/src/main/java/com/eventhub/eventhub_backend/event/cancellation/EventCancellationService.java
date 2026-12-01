package com.eventhub.eventhub_backend.event.cancellation;

import com.eventhub.eventhub_backend.booking.entity.BookingStatus;
import com.eventhub.eventhub_backend.booking.repository.BookingRepository;
import com.eventhub.eventhub_backend.common.audit.AuditService;
import com.eventhub.eventhub_backend.common.exception.AppException;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.event.entity.EventStatus;
import com.eventhub.eventhub_backend.event.repository.EventRepository;
import com.eventhub.eventhub_backend.event.service.EventService;
import com.eventhub.eventhub_backend.user.entity.Role;
import com.eventhub.eventhub_backend.user.repository.UserRepository;
import com.eventhub.eventhub_backend.user.service.CurrentUserService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;

/**
 * Hủy sự kiện (mục 2.7). Organizer gửi yêu cầu kèm lý do:
 * <ul>
 *   <li>chưa có đơn đã thanh toán → hủy ngay;</li>
 *   <li>đã có → chờ admin duyệt, vì sẽ phát sinh hoàn tiền.</li>
 * </ul>
 * Admin tự hủy thì duyệt luôn. Khi duyệt, sự kiện chuyển CANCELLED ngay (ngừng bán), sau đó
 * {@link EventCancellationProcessor} xử lý từng đơn.
 */
@Service
public class EventCancellationService {

    private static final EnumSet<EventCancellationStatus> NOT_REJECTED = EnumSet.complementOf(EnumSet.of(EventCancellationStatus.REJECTED));

    private final EventCancellationRepository repository;
    private final EventRepository eventRepository;
    private final EventService eventService;
    private final BookingRepository bookingRepository;
    private final EventCancellationProcessor processor;
    private final AuditService auditService;
    private final CurrentUserService currentUserService;
    private final UserRepository userRepository;
    private final TransactionTemplate tx;

    public EventCancellationService(EventCancellationRepository repository, EventRepository eventRepository,
                                    EventService eventService, BookingRepository bookingRepository,
                                    EventCancellationProcessor processor, AuditService auditService,
                                    CurrentUserService currentUserService, UserRepository userRepository,
                                    PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.eventRepository = eventRepository;
        this.eventService = eventService;
        this.bookingRepository = bookingRepository;
        this.processor = processor;
        this.auditService = auditService;
        this.currentUserService = currentUserService;
        this.userRepository = userRepository;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public EventCancellationResponse request(String eventId, String reason) {
        String actorId = currentUserService.getCurrentUserId();
        Role role = currentUserService.getCurrentUserRole();
        EventCancellation saved = tx.execute(status -> {
            Event event = eventRepository.findById(eventId).orElseThrow(() -> new AppException(ErrorCode.EVENT_NOT_FOUND));
            if (role != Role.ADMIN && !(role == Role.ORGANIZER && event.getOrganizer().getId().equals(actorId))) {
                throw new AppException(ErrorCode.UNAUTHORIZED);
            }
            if (event.getStatus() == EventStatus.CANCELLED || event.getStatus() == EventStatus.COMPLETED) {
                throw new AppException(ErrorCode.EVENT_CANNOT_BE_UPDATED);
            }
            if (repository.findFirstByEventIdAndStatusIn(eventId, NOT_REJECTED).isPresent()) {
                throw new AppException(ErrorCode.EVENT_CANCELLATION_OPEN);
            }
            EventCancellation cancellation = repository.save(EventCancellation.builder()
                    .event(event)
                    .requestedBy(userRepository.getReferenceById(actorId))
                    .reason(reason.trim())
                    .status(EventCancellationStatus.REQUESTED)
                    .build());
            auditService.record(actorId, "EVENT_CANCELLATION_REQUEST", "EVENT", eventId, reason.trim());
            boolean hasPaidBookings = bookingRepository.countByEventAndStatus(eventId, BookingStatus.CONFIRMED) > 0;
            if (role == Role.ADMIN || !hasPaidBookings) {
                approveLocked(cancellation, actorId, role == Role.ADMIN ? "Admin hủy trực tiếp" : "Chưa có đơn đã thanh toán");
            }
            return cancellation;
        });
        if (saved.getStatus() == EventCancellationStatus.APPROVED) {
            processor.process(saved.getId());
        }
        return get(saved.getId());
    }

    public EventCancellationResponse approve(String cancellationId, String note) {
        String actorId = currentUserService.getCurrentUserId();
        tx.executeWithoutResult(status -> {
            EventCancellation cancellation = repository.findByIdForUpdate(cancellationId)
                    .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));
            if (cancellation.getStatus() != EventCancellationStatus.REQUESTED) {
                throw new AppException(ErrorCode.EVENT_CANCELLATION_INVALID_STATE);
            }
            approveLocked(cancellation, actorId, note);
        });
        processor.process(cancellationId);
        return get(cancellationId);
    }

    public EventCancellationResponse reject(String cancellationId, String note) {
        String actorId = currentUserService.getCurrentUserId();
        tx.executeWithoutResult(status -> {
            EventCancellation cancellation = repository.findByIdForUpdate(cancellationId)
                    .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));
            if (cancellation.getStatus() != EventCancellationStatus.REQUESTED) {
                throw new AppException(ErrorCode.EVENT_CANCELLATION_INVALID_STATE);
            }
            cancellation.setStatus(EventCancellationStatus.REJECTED);
            cancellation.setDecidedBy(userRepository.getReferenceById(actorId));
            cancellation.setDecidedAt(Instant.now());
            cancellation.setDecisionNote(note);
            repository.save(cancellation);
            auditService.record(actorId, "EVENT_CANCELLATION_REJECT", "EVENT", cancellation.getEvent().getId(), note);
        });
        return get(cancellationId);
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public EventCancellationResponse get(String cancellationId) {
        return tx.execute(status -> {
            EventCancellation c = repository.findById(cancellationId).orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));
            return toResponse(c);
        });
    }

    /** Lịch sử yêu cầu hủy của một sự kiện (organizer sở hữu hoặc admin). */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public List<EventCancellationResponse> listForEvent(String eventId) {
        String actorId = currentUserService.getCurrentUserId();
        Role role = currentUserService.getCurrentUserRole();
        return tx.execute(status -> {
            Event event = eventRepository.findById(eventId).orElseThrow(() -> new AppException(ErrorCode.EVENT_NOT_FOUND));
            if (role != Role.ADMIN && !event.getOrganizer().getId().equals(actorId)) {
                throw new AppException(ErrorCode.UNAUTHORIZED);
            }
            return repository.findByEventIdOrderByCreatedAtDesc(eventId).stream().map(this::toResponse).toList();
        });
    }

    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public Page<EventCancellationResponse> list(Collection<EventCancellationStatus> statuses, Pageable pageable) {
        return tx.execute(status -> (statuses == null || statuses.isEmpty()
                ? repository.findAllByOrderByCreatedAtDesc(pageable)
                : repository.findByStatusInOrderByCreatedAtDesc(statuses, pageable)).map(this::toResponse));
    }

    /** Gọi trong transaction, với yêu cầu đang REQUESTED. Ngừng bán ngay bằng cách chuyển sự kiện sang CANCELLED. */
    private void approveLocked(EventCancellation cancellation, String actorId, String note) {
        cancellation.setStatus(EventCancellationStatus.APPROVED);
        cancellation.setDecidedBy(userRepository.getReferenceById(actorId));
        cancellation.setDecidedAt(Instant.now());
        cancellation.setDecisionNote(note);
        repository.save(cancellation);
        Event event = cancellation.getEvent();
        if (event.getStatus() != EventStatus.CANCELLED) {
            // Qua EventService để xóa cache chi tiết sự kiện.
            eventService.cancelEvent(event.getId());
        }
        auditService.record(actorId, "EVENT_CANCELLATION_APPROVE", "EVENT", event.getId(), note);
    }

    private EventCancellationResponse toResponse(EventCancellation c) {
        return EventCancellationResponse.from(c, bookingRepository.countByEventAndStatus(c.getEvent().getId(), BookingStatus.CONFIRMED));
    }
}
