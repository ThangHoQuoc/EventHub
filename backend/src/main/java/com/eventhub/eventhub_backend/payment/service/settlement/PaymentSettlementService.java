package com.eventhub.eventhub_backend.payment.service.settlement;

import com.eventhub.eventhub_backend.booking.entity.Booking;
import com.eventhub.eventhub_backend.booking.entity.BookingItem;
import com.eventhub.eventhub_backend.booking.entity.BookingStatus;
import com.eventhub.eventhub_backend.booking.repository.BookingRepository;
import com.eventhub.eventhub_backend.common.exception.AppException;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.common.observability.BookingMetrics;
import com.eventhub.eventhub_backend.common.observability.LogContext;
import com.eventhub.eventhub_backend.event.entity.Event;
import com.eventhub.eventhub_backend.event.entity.EventStatus;
import com.eventhub.eventhub_backend.notification.service.EmailService;
import com.eventhub.eventhub_backend.payment.entity.Payment;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttempt;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttemptStatus;
import com.eventhub.eventhub_backend.payment.entity.PaymentStatus;
import com.eventhub.eventhub_backend.payment.repository.PaymentAttemptRepository;
import com.eventhub.eventhub_backend.payment.repository.PaymentRepository;
import com.eventhub.eventhub_backend.refund.entity.Refund;
import com.eventhub.eventhub_backend.refund.entity.RefundReason;
import com.eventhub.eventhub_backend.refund.entity.RefundStatus;
import com.eventhub.eventhub_backend.refund.repository.RefundRepository;
import com.eventhub.eventhub_backend.ticket.entity.TicketType;
import com.eventhub.eventhub_backend.ticket.event.TicketAvailabilityChangedEvent;
import com.eventhub.eventhub_backend.ticket.repository.TicketTypeRepository;
import com.eventhub.eventhub_backend.ticketing.dto.response.TicketResponse;
import com.eventhub.eventhub_backend.ticketing.service.TicketService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Ghi nhận kết quả thanh toán từ cổng vào booking. Mỗi phương thức là một transaction.
 *
 * <p>Thứ tự khóa luôn là: Booking → PaymentAttempt → TicketType (theo id tăng dần), giống
 * scheduler hết hạn đơn (Booking → TicketType), để không tạo deadlock.
 *
 * <p>Nguyên tắc: tiền đã về thì luôn có kết quả rõ ràng. Hoặc đơn được xác nhận và phát vé,
 * hoặc attempt chuyển REFUND_REQUIRED kèm bản ghi Refund. Không còn trường hợp
 * "có tiền, không vé, không bản ghi".
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentSettlementService {

    private final BookingRepository bookingRepository;
    private final PaymentAttemptRepository attemptRepository;
    private final PaymentRepository paymentRepository;
    private final RefundRepository refundRepository;
    private final TicketTypeRepository ticketTypeRepository;
    private final TicketService ticketService;
    private final EmailService emailService;
    private final ApplicationEventPublisher eventPublisher;
    private final BookingMetrics bookingMetrics;

    /** Link tạo trước khi có PaymentAttempt dùng bookingId làm TxnRef; tạo attempt tương ứng để xử lý như bình thường. */
    @Transactional
    public PaymentAttempt adoptLegacyAttempt(String bookingId, String provider) {
        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND));
        return attemptRepository.findByTxnRefForUpdate(bookingId).orElseGet(() -> attemptRepository.save(
                PaymentAttempt.builder()
                        .booking(booking)
                        .provider(provider)
                        .txnRef(bookingId)
                        .amount(booking.getTotalAmount())
                        .status(PaymentAttemptStatus.PENDING)
                        .expiresAt(booking.getHoldExpiresAt())
                        .build()));
    }

    /** Cổng báo giao dịch thất bại/bị hủy. Không đụng tới booking: khách vẫn có thể thử lại trong hạn giữ chỗ. */
    @Transactional
    public SettlementOutcome recordFailure(String txnRef, String responseCode, String rawResponse) {
        PaymentAttempt attempt = lockAttemptAfterBooking(txnRef);
        try (LogContext.Scope ignored = LogContext.booking(attempt.getBooking().getId())) {
            return recorded(doRecordFailure(attempt, responseCode, rawResponse));
        }
    }

    private SettlementOutcome doRecordFailure(PaymentAttempt attempt, String responseCode, String rawResponse) {
        Booking booking = attempt.getBooking();
        if (attempt.getStatus().isFinal()) {
            return outcome(attempt, booking, true);
        }
        attempt.setStatus(PaymentAttemptStatus.FAILED);
        attempt.setProviderResponseCode(responseCode);
        attempt.setRawResponse(rawResponse);
        attempt.setCompletedAt(Instant.now());
        return outcome(attempt, booking, false);
    }

    /** Cổng báo đã trừ tiền thành công. */
    @Transactional
    public SettlementOutcome settleSuccess(String txnRef, String provider, String providerTransactionId,
                                           String responseCode, String rawResponse, Instant paidAt) {
        PaymentAttempt attempt = lockAttemptAfterBooking(txnRef);
        try (LogContext.Scope ignored = LogContext.booking(attempt.getBooking().getId())) {
            return recorded(doSettleSuccess(attempt, provider, providerTransactionId, responseCode, rawResponse, paidAt));
        }
    }

    private SettlementOutcome doSettleSuccess(PaymentAttempt attempt, String provider, String providerTransactionId,
                                              String responseCode, String rawResponse, Instant paidAt) {
        Booking booking = attempt.getBooking();
        if (attempt.getStatus().isFinal()) {
            return outcome(attempt, booking, true);
        }

        attempt.setProviderTransactionId(providerTransactionId);
        attempt.setProviderResponseCode(responseCode);
        attempt.setRawResponse(rawResponse);
        attempt.setCompletedAt(paidAt);

        switch (booking.getStatus()) {
            case PENDING_PAYMENT -> {
                if (!isSellable(booking, paidAt)) {
                    // Sự kiện đã hủy trong lúc khách đang trả tiền: trả chỗ, hủy đơn, hoàn tiền.
                    releaseInventory(booking);
                    booking.setStatus(BookingStatus.CANCELLED);
                    requireRefund(attempt, booking, RefundReason.EVENT_UNAVAILABLE);
                } else {
                    // Chỗ vẫn đang được giữ (kể cả khi đã quá hạn mà scheduler chưa chạy).
                    PaymentAttemptStatus status = paidAt.isAfter(booking.getHoldExpiresAt())
                            ? PaymentAttemptStatus.SUCCESS_LATE : PaymentAttemptStatus.SUCCESS;
                    confirm(attempt, booking, provider, providerTransactionId, paidAt, status);
                }
            }
            case EXPIRED, CANCELLED -> {
                // Chỗ đã trả lại kho. Còn vé thì giữ lại và phát vé, hết thì hoàn tiền.
                if (!isSellable(booking, paidAt) || saleWindowClosed(booking, paidAt)) {
                    requireRefund(attempt, booking, RefundReason.EVENT_UNAVAILABLE);
                } else if (reReserveInventory(booking)) {
                    confirm(attempt, booking, provider, providerTransactionId, paidAt, PaymentAttemptStatus.SUCCESS_LATE);
                } else {
                    requireRefund(attempt, booking, RefundReason.NO_INVENTORY);
                }
            }
            // REFUNDED: khách đã hoàn vé, khoản trả thêm cũng phải hoàn.
            case CONFIRMED, REFUNDED -> requireRefund(attempt, booking, RefundReason.DUPLICATE_PAYMENT);
        }
        return outcome(attempt, booking, false);
    }

    private SettlementOutcome recorded(SettlementOutcome outcome) {
        bookingMetrics.paymentSettled(outcome.attemptStatus().name(), outcome.alreadyProcessed());
        log.info("Payment {} settled: attempt={} booking={}{}", outcome.txnRef(), outcome.attemptStatus(),
                outcome.bookingStatus(), outcome.alreadyProcessed() ? " (duplicate notification, no change)" : "");
        return outcome;
    }

    private PaymentAttempt lockAttemptAfterBooking(String txnRef) {
        PaymentAttempt unlocked = attemptRepository.findByTxnRef(txnRef)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));
        // Khóa booking trước, rồi mới khóa attempt (cùng thứ tự với scheduler hết hạn đơn).
        bookingRepository.findByIdForUpdate(unlocked.getBooking().getId())
                .orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND));
        return attemptRepository.findByTxnRefForUpdate(txnRef)
                .orElseThrow(() -> new AppException(ErrorCode.RESOURCE_NOT_FOUND));
    }

    private void confirm(PaymentAttempt attempt, Booking booking, String provider, String providerTransactionId,
                         Instant paidAt, PaymentAttemptStatus status) {
        booking.setStatus(BookingStatus.CONFIRMED);
        bookingRepository.save(booking);
        paymentRepository.save(Payment.builder()
                .booking(booking)
                .amount(attempt.getAmount())
                .status(PaymentStatus.SUCCESS)
                .provider(provider)
                .providerTransactionId(StringUtils.hasText(providerTransactionId) ? providerTransactionId : attempt.getTxnRef())
                .paidAt(paidAt)
                .build());
        attempt.setStatus(status);
        List<TicketResponse> tickets = ticketService.issueTicketsForBooking(booking);
        // EmailServiceImpl tự hoãn gửi tới sau commit.
        emailService.sendTicketConfirmationEmail(booking, tickets);
        if (status == PaymentAttemptStatus.SUCCESS_LATE) {
            log.info("Late payment {} for booking {} accepted; inventory was still available", attempt.getTxnRef(), booking.getId());
        }
    }

    private void requireRefund(PaymentAttempt attempt, Booking booking, RefundReason reason) {
        attempt.setStatus(PaymentAttemptStatus.REFUND_REQUIRED);
        Refund refund = refundRepository.findActiveByPaymentAttemptId(attempt.getId()).orElseGet(() -> refundRepository.save(
                Refund.builder()
                        .booking(booking)
                        .paymentAttempt(attempt)
                        .amount(attempt.getAmount())
                        .reason(reason)
                        // Hoàn tiền bắt buộc: tự duyệt, job hoàn tiền gọi cổng ở lượt kế tiếp.
                        .status(RefundStatus.APPROVED)
                        .nextAttemptAt(Instant.now())
                        .note("Tự tạo khi nhận thanh toán " + attempt.getTxnRef())
                        .build()));
        log.warn("Payment {} for booking {} cannot be honoured ({}); refund {} requested",
                attempt.getTxnRef(), booking.getId(), reason, refund.getId());
        emailService.sendRefundNoticeEmail(booking, refund.getAmount(), reason);
    }

    /** Thanh toán trễ tới khi loại vé đã đóng bán (hoặc tạm dừng): không giữ lại chỗ, hoàn tiền. */
    private boolean saleWindowClosed(Booking booking, Instant at) {
        return booking.getItems().stream().anyMatch(item -> item.getTicketType().saleBlockedReason(at) != null);
    }

    private boolean isSellable(Booking booking, Instant at) {
        if (booking.getItems() == null || booking.getItems().isEmpty()) {
            return false;
        }
        Event event = booking.getItems().getFirst().getTicketType().getEvent();
        return event != null && event.getStatus() == EventStatus.PUBLISHED
                && event.getEndAt() != null && event.getEndAt().isAfter(at);
    }

    /** Khóa mọi loại vé theo id tăng dần, kiểm tra đủ chỗ cho cả đơn rồi mới cộng: không có trường hợp giữ được một nửa. */
    private boolean reReserveInventory(Booking booking) {
        Map<String, Integer> quantities = quantitiesByTicketType(booking);
        Map<String, TicketType> locked = new TreeMap<>();
        for (String id : quantities.keySet()) {
            locked.put(id, ticketTypeRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> new AppException(ErrorCode.TICKET_TYPE_NOT_FOUND)));
        }
        for (Map.Entry<String, TicketType> entry : locked.entrySet()) {
            TicketType type = entry.getValue();
            // Không lấy phần đang giữ cho lời mời waitlist.
            if (type.getQuantity() == null || type.publicAvailable() < quantities.get(entry.getKey())) {
                return false;
            }
        }
        locked.forEach((id, type) -> {
            int sold = type.getSoldQuantity() == null ? 0 : type.getSoldQuantity();
            type.setSoldQuantity(sold + quantities.get(id));
            ticketTypeRepository.save(type);
        });
        return true;
    }

    private void releaseInventory(Booking booking) {
        quantitiesByTicketType(booking).forEach((id, quantity) -> {
            TicketType type = ticketTypeRepository.findByIdForUpdate(id)
                    .orElseThrow(() -> new AppException(ErrorCode.TICKET_TYPE_NOT_FOUND));
            int sold = type.getSoldQuantity() == null ? 0 : type.getSoldQuantity();
            type.setSoldQuantity(Math.max(0, sold - quantity));
            ticketTypeRepository.save(type);
            eventPublisher.publishEvent(new TicketAvailabilityChangedEvent(id));
        });
    }

    private Map<String, Integer> quantitiesByTicketType(Booking booking) {
        Map<String, Integer> quantities = new TreeMap<>();
        for (BookingItem item : booking.getItems()) {
            quantities.merge(item.getTicketType().getId(), item.getQuantity(), Integer::sum);
        }
        return quantities;
    }

    private SettlementOutcome outcome(PaymentAttempt attempt, Booking booking, boolean alreadyProcessed) {
        return new SettlementOutcome(booking.getId(), attempt.getTxnRef(), attempt.getStatus(), booking.getStatus(), alreadyProcessed);
    }
}
