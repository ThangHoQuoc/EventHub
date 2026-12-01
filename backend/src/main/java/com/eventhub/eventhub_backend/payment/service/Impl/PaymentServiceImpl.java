package com.eventhub.eventhub_backend.payment.service.Impl;

import com.eventhub.eventhub_backend.booking.entity.Booking;
import com.eventhub.eventhub_backend.booking.entity.BookingStatus;
import com.eventhub.eventhub_backend.booking.repository.BookingRepository;
import com.eventhub.eventhub_backend.common.audit.AuditService;
import com.eventhub.eventhub_backend.common.exception.AppException;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.notification.service.EmailService;
import com.eventhub.eventhub_backend.payment.dto.request.ConfirmPaymentRequest;
import com.eventhub.eventhub_backend.payment.dto.response.PaymentResponse;
import com.eventhub.eventhub_backend.payment.entity.Payment;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttempt;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttemptStatus;
import com.eventhub.eventhub_backend.payment.entity.PaymentStatus;
import com.eventhub.eventhub_backend.payment.repository.PaymentAttemptRepository;
import com.eventhub.eventhub_backend.payment.repository.PaymentRepository;
import com.eventhub.eventhub_backend.payment.service.PaymentService;
import com.eventhub.eventhub_backend.ticketing.dto.response.TicketResponse;
import com.eventhub.eventhub_backend.ticketing.service.TicketService;
import com.eventhub.eventhub_backend.user.service.CurrentUserService;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Xác nhận thanh toán thủ công (admin), ví dụ khách chuyển khoản. Luồng VNPay nằm ở VnpayPaymentServiceImpl
 * + PaymentSettlementService.
 *
 * <p>Bắt buộc nhập số tiền (phải khớp tổng đơn) và lý do. Mỗi lần xác nhận tạo một PaymentAttempt
 * (để đối soát thấy) và một dòng audit log ghi ai xác nhận.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class PaymentServiceImpl implements PaymentService {

    BookingRepository bookingRepository;
    PaymentRepository paymentRepository;
    PaymentAttemptRepository attemptRepository;
    TicketService ticketService;
    EmailService emailService;
    AuditService auditService;
    CurrentUserService currentUserService;

    @Override
    @Transactional
    public PaymentResponse confirmPayment(ConfirmPaymentRequest request) {
        validateRequest(request);

        Booking booking = bookingRepository.findByIdForUpdate(request.getBookingId())
                .orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND));

        Optional<Payment> existingPayment = paymentRepository.findByProviderAndProviderTransactionId(
                request.getProvider(), request.getProviderTransactionId());

        if (existingPayment.isPresent()) {
            return handleExistingPayment(existingPayment.get(), request);
        }

        if (booking.getStatus() != BookingStatus.PENDING_PAYMENT) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
        if (booking.getTotalAmount() == null || request.getAmount().compareTo(booking.getTotalAmount()) != 0) {
            throw new AppException(ErrorCode.PAYMENT_AMOUNT_MISMATCH);
        }

        Instant now = Instant.now();
        booking.setStatus(BookingStatus.CONFIRMED);
        bookingRepository.save(booking);

        attemptRepository.save(PaymentAttempt.builder()
                .booking(booking)
                .provider(request.getProvider())
                .txnRef(manualTxnRef(request))
                .amount(booking.getTotalAmount())
                .status(PaymentAttemptStatus.SUCCESS)
                .expiresAt(booking.getHoldExpiresAt() != null ? booking.getHoldExpiresAt() : now)
                .providerTransactionId(request.getProviderTransactionId())
                .rawResponse("manual: " + request.getReason())
                .completedAt(now)
                .build());

        Payment savedPayment = paymentRepository.save(Payment.builder()
                .booking(booking)
                .amount(booking.getTotalAmount())
                .status(PaymentStatus.SUCCESS)
                .provider(request.getProvider())
                .providerTransactionId(request.getProviderTransactionId())
                .paidAt(now)
                .build());

        auditService.record(currentUserService.getCurrentUserId(), "PAYMENT_MANUAL_CONFIRM", "BOOKING", booking.getId(),
                "provider=" + request.getProvider() + "; txn=" + request.getProviderTransactionId()
                        + "; amount=" + request.getAmount().toPlainString() + "; reason=" + request.getReason());

        List<TicketResponse> issuedTickets = ticketService.issueTicketsForBooking(booking);
        emailService.sendTicketConfirmationEmail(booking, issuedTickets);

        return toResponse(savedPayment);
    }

    private void validateRequest(ConfirmPaymentRequest request) {
        if (request == null || !StringUtils.hasText(request.getBookingId()) || !StringUtils.hasText(request.getProvider())
                || !StringUtils.hasText(request.getProviderTransactionId()) || request.getAmount() == null
                || request.getAmount().signum() <= 0 || !StringUtils.hasText(request.getReason())) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
    }

    /** TxnRef của attempt tay: duy nhất theo (provider, mã giao dịch), vì Payment cũng duy nhất theo cặp này. */
    private static String manualTxnRef(ConfirmPaymentRequest request) {
        String ref = "M:" + request.getProvider().trim() + ":" + request.getProviderTransactionId().trim();
        return ref.length() <= 64 ? ref : ref.substring(0, 64);
    }

    private PaymentResponse handleExistingPayment(Payment payment, ConfirmPaymentRequest request) {
        if (!request.getBookingId().equals(payment.getBooking().getId())) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }

        if (payment.getStatus() != PaymentStatus.SUCCESS) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }

        return toResponse(payment);
    }

    private PaymentResponse toResponse(Payment payment) {
        return PaymentResponse.builder()
                .id(payment.getId())
                .bookingId(payment.getBooking().getId())
                .amount(payment.getAmount())
                .status(payment.getStatus())
                .provider(payment.getProvider())
                .providerTransactionId(payment.getProviderTransactionId())
                .paidAt(payment.getPaidAt())
                .bookingStatus(payment.getBooking().getStatus())
                .build();
    }
}
