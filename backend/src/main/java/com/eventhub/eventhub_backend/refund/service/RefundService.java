package com.eventhub.eventhub_backend.refund.service;

import com.eventhub.eventhub_backend.booking.entity.Booking;
import com.eventhub.eventhub_backend.booking.entity.BookingStatus;
import com.eventhub.eventhub_backend.booking.repository.BookingRepository;
import com.eventhub.eventhub_backend.booking.service.inventory.InventoryService;
import com.eventhub.eventhub_backend.common.audit.AuditService;
import com.eventhub.eventhub_backend.common.exception.AppException;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.notification.service.EmailService;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttempt;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttemptStatus;
import com.eventhub.eventhub_backend.payment.repository.PaymentAttemptRepository;
import com.eventhub.eventhub_backend.refund.dto.RefundQuoteResponse;
import com.eventhub.eventhub_backend.refund.dto.RefundResponse;
import com.eventhub.eventhub_backend.refund.entity.Refund;
import com.eventhub.eventhub_backend.refund.entity.RefundPolicy;
import com.eventhub.eventhub_backend.refund.entity.RefundReason;
import com.eventhub.eventhub_backend.refund.entity.RefundStatus;
import com.eventhub.eventhub_backend.refund.repository.RefundRepository;
import com.eventhub.eventhub_backend.ticketing.entity.Ticket;
import com.eventhub.eventhub_backend.ticketing.entity.TicketStatus;
import com.eventhub.eventhub_backend.ticketing.repository.TicketRepository;
import com.eventhub.eventhub_backend.user.entity.Role;
import com.eventhub.eventhub_backend.user.repository.UserRepository;
import com.eventhub.eventhub_backend.user.service.CurrentUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;

/**
 * Nghiệp vụ hoàn tiền (mục 2.6): khách yêu cầu theo chính sách đã chụp vào đơn, admin duyệt/từ chối,
 * job {@link RefundProcessor} gọi cổng. Mọi đổi trạng thái đi qua {@link Refund#transitionTo} và ghi audit log.
 *
 * <p>Thứ tự khóa: Booking → Refund → TicketType.
 */
@Service
@RequiredArgsConstructor
public class RefundService {

    static final List<PaymentAttemptStatus> PAID = List.of(PaymentAttemptStatus.SUCCESS, PaymentAttemptStatus.SUCCESS_LATE);
    /** Yêu cầu của khách còn hiệu lực (chưa bị từ chối): không cho gửi thêm. */
    static final EnumSet<RefundStatus> OPEN_OR_DONE = EnumSet.complementOf(EnumSet.of(RefundStatus.REJECTED));

    private final RefundRepository refundRepository;
    private final BookingRepository bookingRepository;
    private final PaymentAttemptRepository attemptRepository;
    private final TicketRepository ticketRepository;
    private final InventoryService inventoryService;
    private final EmailService emailService;
    private final AuditService auditService;
    private final CurrentUserService currentUserService;
    private final UserRepository userRepository;

    // ---------- Khách ----------

    @Transactional(readOnly = true)
    public RefundQuoteResponse quote(String bookingId) {
        Booking booking = bookingRepository.findById(bookingId).orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND));
        requireOwner(booking);
        return quote(booking, Instant.now());
    }

    @Transactional
    public RefundResponse request(String bookingId, String note) {
        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND));
        requireOwner(booking);
        Instant now = Instant.now();
        RefundQuoteResponse quote = quote(booking, now);
        if (!quote.eligible()) {
            throw new AppException(ErrorCode.REFUND_NOT_ALLOWED);
        }
        Refund refund = refundRepository.save(Refund.builder()
                .booking(booking)
                .paymentAttempt(paidAttempt(booking.getId()))
                .amount(quote.amount())
                .reason(RefundReason.CUSTOMER_REQUEST)
                .status(RefundStatus.REQUESTED)
                .note(trim(note))
                .requestedBy(userRepository.getReferenceById(currentUserService.getCurrentUserId()))
                .build());
        auditService.record(currentUserService.getCurrentUserId(), "REFUND_REQUEST", "REFUND", refund.getId(),
                "booking=" + booking.getId() + "; percent=" + quote.percent() + "; amount=" + quote.amount().toPlainString());
        return RefundResponse.from(refund);
    }

    @Transactional(readOnly = true)
    public List<RefundResponse> listForBooking(String bookingId) {
        Booking booking = bookingRepository.findById(bookingId).orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND));
        requireOwner(booking);
        return refundRepository.findByBookingIdOrderByCreatedAtAsc(bookingId).stream().map(RefundResponse::from).toList();
    }

    RefundQuoteResponse quote(Booking booking, Instant now) {
        Event event = eventOf(booking);
        RefundPolicy policy = booking.getRefundPolicy() == null ? RefundPolicy.NO_REFUND : booking.getRefundPolicy();
        int percent = policy.refundPercent(now, event == null ? null : event.getStartAt());
        BigDecimal amount = RefundPolicy.amountFor(booking.getTotalAmount(), percent);
        String blocked = null;
        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            blocked = "Chỉ hoàn được đơn đã thanh toán";
        } else if (booking.getTotalAmount() == null || booking.getTotalAmount().signum() <= 0) {
            blocked = "Đơn miễn phí không có tiền để hoàn";
        } else if (refundRepository.existsByBookingIdAndReasonAndStatusIn(booking.getId(), RefundReason.CUSTOMER_REQUEST, OPEN_OR_DONE)) {
            blocked = "Đơn này đã có yêu cầu hoàn";
        } else if (ticketRepository.findByBookingId(booking.getId()).stream().anyMatch(t -> t.getStatus() == TicketStatus.USED)) {
            blocked = "Vé đã được dùng để vào cổng";
        } else if (percent <= 0 || amount.signum() <= 0) {
            blocked = policy == RefundPolicy.NO_REFUND ? "Sự kiện này không cho hoàn vé" : "Đã quá hạn hoàn vé theo chính sách";
        }
        return RefundQuoteResponse.builder()
                .bookingId(booking.getId())
                .policy(policy)
                .eligible(blocked == null)
                .percent(blocked == null ? percent : 0)
                .amount(blocked == null ? amount : BigDecimal.ZERO)
                .bookingTotal(booking.getTotalAmount())
                .eventStartAt(event == null ? null : event.getStartAt())
                .blockedReason(blocked)
                .build();
    }

    // ---------- Admin ----------

    @Transactional(readOnly = true)
    public Page<RefundResponse> list(Collection<RefundStatus> statuses, Pageable pageable) {
        Page<Refund> page = statuses == null || statuses.isEmpty()
                ? refundRepository.findAllByOrderByCreatedAtDesc(pageable)
                : refundRepository.findByStatusInOrderByCreatedAtDesc(statuses, pageable);
        return page.map(RefundResponse::from);
    }

    /** Duyệt yêu cầu của khách: hủy vé, trả chỗ về kho, đơn thành REFUNDED, job sẽ gọi cổng. */
    @Transactional
    public RefundResponse approve(String refundId, String note) {
        Locked locked = lock(refundId);
        Refund refund = locked.refund();
        Booking booking = locked.booking();
        if (refund.getStatus() != RefundStatus.REQUESTED) {
            throw new AppException(ErrorCode.REFUND_INVALID_STATE);
        }
        if (booking.getStatus() != BookingStatus.CONFIRMED) {
            throw new AppException(ErrorCode.REFUND_NOT_ALLOWED);
        }
        List<Ticket> tickets = ticketRepository.findByBookingId(booking.getId());
        if (tickets.stream().anyMatch(t -> t.getStatus() == TicketStatus.USED)) {
            throw new AppException(ErrorCode.REFUND_NOT_ALLOWED);
        }
        tickets.forEach(t -> {
            if (t.getStatus() == TicketStatus.VALID) {
                t.setStatus(TicketStatus.CANCELLED);
            }
        });
        ticketRepository.saveAll(tickets);
        inventoryService.release(booking);
        booking.setStatus(BookingStatus.REFUNDED);
        bookingRepository.save(booking);

        refund.transitionTo(RefundStatus.APPROVED);
        decide(refund, note);
        refund.setNextAttemptAt(Instant.now());
        auditService.record(currentUserService.getCurrentUserId(), "REFUND_APPROVE", "REFUND", refund.getId(), trim(note));
        emailService.sendRefundNoticeEmail(booking, refund.getAmount(), refund.getReason());
        return RefundResponse.from(refund);
    }

    @Transactional
    public RefundResponse reject(String refundId, String note) {
        Locked locked = lock(refundId);
        Refund refund = locked.refund();
        if (refund.getStatus() != RefundStatus.REQUESTED) {
            throw new AppException(ErrorCode.REFUND_INVALID_STATE);
        }
        if (refund.getReason().isMandatory()) {
            // Hoàn bắt buộc (tiền về mà không giao được vé, sự kiện hủy) không được từ chối.
            throw new AppException(ErrorCode.REFUND_INVALID_STATE);
        }
        refund.transitionTo(RefundStatus.REJECTED);
        decide(refund, note);
        auditService.record(currentUserService.getCurrentUserId(), "REFUND_REJECT", "REFUND", refund.getId(), trim(note));
        return RefundResponse.from(refund);
    }

    /** Thử gọi cổng lại cho yêu cầu đã FAILED (ví dụ sau khi kiểm tra trên trang merchant). */
    @Transactional
    public RefundResponse retry(String refundId) {
        Refund refund = lock(refundId).refund();
        if (refund.getStatus() != RefundStatus.FAILED) {
            throw new AppException(ErrorCode.REFUND_INVALID_STATE);
        }
        refund.transitionTo(RefundStatus.APPROVED);
        refund.setAttempts(0);
        refund.setNextAttemptAt(Instant.now());
        auditService.record(currentUserService.getCurrentUserId(), "REFUND_RETRY", "REFUND", refund.getId(), refund.getLastError());
        return RefundResponse.from(refund);
    }

    /** Admin đã hoàn tay (chuyển khoản, hoặc thao tác trên trang merchant): đóng yêu cầu. */
    @Transactional
    public RefundResponse markSucceeded(String refundId, String providerRef, String note) {
        Refund refund = lock(refundId).refund();
        if (!refund.getStatus().canTransitionTo(RefundStatus.SUCCEEDED)) {
            throw new AppException(ErrorCode.REFUND_INVALID_STATE);
        }
        refund.transitionTo(RefundStatus.SUCCEEDED);
        refund.setProviderRef(providerRef.trim());
        refund.setCompletedAt(Instant.now());
        refund.setNextAttemptAt(null);
        if (note != null && !note.isBlank()) {
            refund.setNote(appendNote(refund.getNote(), note));
        }
        auditService.record(currentUserService.getCurrentUserId(), "REFUND_MARK_SUCCEEDED", "REFUND", refund.getId(),
                "ref=" + providerRef.trim() + (note == null ? "" : "; " + note.trim()));
        return RefundResponse.from(refund);
    }

    // ---------- Nội bộ ----------

    /** Attempt thành công gần nhất của đơn; null khi đơn trả tay trước khi có PaymentAttempt. */
    PaymentAttempt paidAttempt(String bookingId) {
        List<PaymentAttempt> paid = attemptRepository.findPaidByBooking(bookingId, PAID);
        return paid.isEmpty() ? null : paid.getFirst();
    }

    private Locked lock(String refundId) {
        Refund unlocked = refundRepository.findById(refundId).orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));
        Booking booking = bookingRepository.findByIdForUpdate(unlocked.getBooking().getId())
                .orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND));
        Refund refund = refundRepository.findByIdForUpdate(refundId).orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));
        return new Locked(booking, refund);
    }

    private void decide(Refund refund, String note) {
        refund.setDecidedBy(userRepository.getReferenceById(currentUserService.getCurrentUserId()));
        refund.setDecidedAt(Instant.now());
        if (note != null && !note.isBlank()) {
            refund.setNote(appendNote(refund.getNote(), note));
        }
    }

    private void requireOwner(Booking booking) {
        if (currentUserService.getCurrentUserRole() == Role.ADMIN) {
            return;
        }
        if (booking.getCustomer() == null || !booking.getCustomer().getId().equals(currentUserService.getCurrentUserId())) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
    }

    private static Event eventOf(Booking booking) {
        return booking.getItems() == null || booking.getItems().isEmpty() ? null
                : booking.getItems().getFirst().getTicketType().getEvent();
    }

    private static String appendNote(String existing, String note) {
        String add = note.trim();
        return existing == null || existing.isBlank() ? add : existing + "\n" + add;
    }

    private static String trim(String note) {
        return note == null || note.isBlank() ? null : note.trim();
    }

    private record Locked(Booking booking, Refund refund) {
    }
}
