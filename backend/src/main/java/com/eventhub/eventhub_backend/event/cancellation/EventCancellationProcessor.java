package com.eventhub.eventhub_backend.event.cancellation;

import com.eventhub.eventhub_backend.booking.entity.Booking;
import com.eventhub.eventhub_backend.booking.entity.BookingStatus;
import com.eventhub.eventhub_backend.booking.repository.BookingRepository;
import com.eventhub.eventhub_backend.booking.service.inventory.InventoryService;
import com.eventhub.eventhub_backend.common.audit.AuditService;
import com.eventhub.eventhub_backend.notification.service.EmailService;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttempt;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttemptStatus;
import com.eventhub.eventhub_backend.payment.repository.PaymentAttemptRepository;
import com.eventhub.eventhub_backend.refund.entity.Refund;
import com.eventhub.eventhub_backend.refund.entity.RefundReason;
import com.eventhub.eventhub_backend.refund.entity.RefundStatus;
import com.eventhub.eventhub_backend.refund.repository.RefundRepository;
import com.eventhub.eventhub_backend.ticketing.entity.Ticket;
import com.eventhub.eventhub_backend.ticketing.entity.TicketStatus;
import com.eventhub.eventhub_backend.ticketing.repository.TicketRepository;
import com.eventhub.eventhub_backend.waitlist.entity.WaitlistEntryStatus;
import com.eventhub.eventhub_backend.waitlist.entity.WaitlistOfferStatus;
import com.eventhub.eventhub_backend.waitlist.repository.WaitlistEntryRepository;
import com.eventhub.eventhub_backend.waitlist.repository.WaitlistOfferRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;

/**
 * Xử lý một yêu cầu hủy đã duyệt: từng đơn một, mỗi đơn một transaction ngắn, nên sự kiện lớn không khóa cả bảng
 * và app chết giữa chừng thì chạy lại từ đầu vẫn đúng (idempotent):
 *
 * <ul>
 *   <li>Đơn chờ thanh toán → CANCELLED, trả chỗ, link thanh toán đang mở → EXPIRED. Tiền về muộn sẽ được
 *       PaymentSettlementService hoàn vì sự kiện không còn mở bán.</li>
 *   <li>Đơn đã thanh toán → vé CANCELLED, đơn REFUNDED (hoặc CANCELLED nếu miễn phí), một Refund 100%
 *       lý do EVENT_CANCELLED ở trạng thái APPROVED (unique theo đơn), email báo khách (dedupe theo đơn).</li>
 *   <li>Danh sách chờ của sự kiện đóng lại.</li>
 * </ul>
 */
@Slf4j
@Service
public class EventCancellationProcessor {

    private final EventCancellationRepository cancellationRepository;
    private final BookingRepository bookingRepository;
    private final PaymentAttemptRepository attemptRepository;
    private final RefundRepository refundRepository;
    private final TicketRepository ticketRepository;
    private final com.eventhub.eventhub_backend.ticket.repository.TicketTypeRepository ticketTypeRepository;
    private final InventoryService inventoryService;
    private final WaitlistEntryRepository waitlistEntryRepository;
    private final WaitlistOfferRepository waitlistOfferRepository;
    private final EmailService emailService;
    private final AuditService auditService;
    private final TransactionTemplate tx;

    public EventCancellationProcessor(EventCancellationRepository cancellationRepository, BookingRepository bookingRepository,
                                      PaymentAttemptRepository attemptRepository, RefundRepository refundRepository,
                                      TicketRepository ticketRepository, InventoryService inventoryService,
                                      WaitlistEntryRepository waitlistEntryRepository,
                                      WaitlistOfferRepository waitlistOfferRepository, EmailService emailService,
                                      AuditService auditService, PlatformTransactionManager transactionManager,
                                      com.eventhub.eventhub_backend.ticket.repository.TicketTypeRepository ticketTypeRepository) {
        this.ticketTypeRepository = ticketTypeRepository;
        this.cancellationRepository = cancellationRepository;
        this.bookingRepository = bookingRepository;
        this.attemptRepository = attemptRepository;
        this.refundRepository = refundRepository;
        this.ticketRepository = ticketRepository;
        this.inventoryService = inventoryService;
        this.waitlistEntryRepository = waitlistEntryRepository;
        this.waitlistOfferRepository = waitlistOfferRepository;
        this.emailService = emailService;
        this.auditService = auditService;
        this.tx = new TransactionTemplate(transactionManager);
    }

    /** @return true khi yêu cầu đã COMPLETED sau lần chạy này */
    public boolean process(String cancellationId) {
        String[] target = tx.execute(status -> cancellationRepository.findById(cancellationId)
                .map(c -> new String[]{c.getStatus().name(), c.getEvent().getId(), c.getEvent().getTitle()})
                .orElse(null));
        if (target == null || !EventCancellationStatus.APPROVED.name().equals(target[0])) {
            return target != null && EventCancellationStatus.COMPLETED.name().equals(target[0]);
        }
        String eventId = target[1];
        String eventTitle = target[2];

        List<String> bookingIds = bookingRepository.findIdsByEventAndStatusIn(eventId,
                List.of(BookingStatus.PENDING_PAYMENT, BookingStatus.CONFIRMED));
        int failures = 0;
        for (String bookingId : bookingIds) {
            try {
                tx.executeWithoutResult(status -> processBooking(bookingId, eventTitle));
            } catch (Exception e) {
                failures++;
                log.error("Cancelling booking {} of event {} failed; will retry", bookingId, eventId, e);
            }
        }
        if (failures > 0) {
            // Để APPROVED: scheduler chạy lại, các đơn đã xử lý sẽ được bỏ qua.
            return false;
        }

        Boolean done = tx.execute(status -> {
            waitlistOfferRepository.closeForEvent(eventId, List.of(WaitlistOfferStatus.CREATED), WaitlistOfferStatus.EXPIRED);
            ticketTypeRepository.clearOfferedForEvent(eventId);
            waitlistEntryRepository.closeForEvent(eventId, List.of(WaitlistEntryStatus.WAITING, WaitlistEntryStatus.OFFERED),
                    WaitlistEntryStatus.CANCELLED);
            EventCancellation locked = cancellationRepository.findByIdForUpdate(cancellationId).orElseThrow();
            if (locked.getStatus() != EventCancellationStatus.APPROVED) {
                return locked.getStatus() == EventCancellationStatus.COMPLETED;
            }
            locked.setStatus(EventCancellationStatus.COMPLETED);
            locked.setCompletedAt(Instant.now());
            cancellationRepository.save(locked);
            auditService.record(null, "EVENT_CANCELLATION_COMPLETE", "EVENT", eventId, "bookings=" + bookingIds.size());
            return true;
        });
        return Boolean.TRUE.equals(done);
    }

    private void processBooking(String bookingId, String eventTitle) {
        Booking booking = bookingRepository.findByIdForUpdate(bookingId).orElse(null);
        if (booking == null) {
            return;
        }
        switch (booking.getStatus()) {
            case PENDING_PAYMENT -> {
                inventoryService.release(booking);
                booking.setStatus(BookingStatus.CANCELLED);
                bookingRepository.save(booking);
                attemptRepository.markPendingAttempts(List.of(bookingId), PaymentAttemptStatus.PENDING, PaymentAttemptStatus.EXPIRED);
            }
            case CONFIRMED -> {
                List<Ticket> tickets = ticketRepository.findByBookingId(bookingId);
                tickets.forEach(t -> {
                    if (t.getStatus() == TicketStatus.VALID) {
                        t.setStatus(TicketStatus.CANCELLED);
                    }
                });
                ticketRepository.saveAll(tickets);

                // Yêu cầu hoàn theo chính sách đang chờ duyệt: thay bằng hoàn 100% do hủy sự kiện.
                refundRepository.findByBookingIdOrderByCreatedAtAsc(bookingId).stream()
                        .filter(r -> r.getReason() == RefundReason.CUSTOMER_REQUEST && r.getStatus() == RefundStatus.REQUESTED)
                        .forEach(r -> {
                            r.transitionTo(RefundStatus.REJECTED);
                            r.setNote((r.getNote() == null ? "" : r.getNote() + "\n") + "Thay bằng hoàn 100% do sự kiện bị hủy");
                            refundRepository.save(r);
                        });

                boolean paid = booking.getTotalAmount() != null && booking.getTotalAmount().signum() > 0;
                if (paid && !refundRepository.existsByBookingIdAndReason(bookingId, RefundReason.EVENT_CANCELLED)) {
                    List<PaymentAttempt> attempts = attemptRepository.findPaidByBooking(bookingId,
                            List.of(PaymentAttemptStatus.SUCCESS, PaymentAttemptStatus.SUCCESS_LATE));
                    refundRepository.save(Refund.builder()
                            .booking(booking)
                            .paymentAttempt(attempts.isEmpty() ? null : attempts.getFirst())
                            .amount(booking.getTotalAmount())
                            .reason(RefundReason.EVENT_CANCELLED)
                            .status(RefundStatus.APPROVED)
                            .nextAttemptAt(Instant.now())
                            .note("Tự tạo khi hủy sự kiện")
                            .build());
                }
                booking.setStatus(paid ? BookingStatus.REFUNDED : BookingStatus.CANCELLED);
                bookingRepository.save(booking);
                emailService.sendEventCancelledEmail(booking, eventTitle, paid ? booking.getTotalAmount() : null);
            }
            default -> {
                // Đơn đã xử lý ở lần chạy trước hoặc vốn đã kết thúc.
            }
        }
    }
}
