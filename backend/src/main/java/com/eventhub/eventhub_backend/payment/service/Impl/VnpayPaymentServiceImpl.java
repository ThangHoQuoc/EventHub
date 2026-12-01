package com.eventhub.eventhub_backend.payment.service.Impl;

import com.eventhub.eventhub_backend.booking.entity.Booking;
import com.eventhub.eventhub_backend.booking.entity.BookingStatus;
import com.eventhub.eventhub_backend.booking.repository.BookingRepository;
import com.eventhub.eventhub_backend.common.exception.AppException;
import com.eventhub.eventhub_backend.common.exception.ErrorCode;
import com.eventhub.eventhub_backend.common.observability.LogContext;
import com.eventhub.eventhub_backend.payment.config.VNPayConfig;
import com.eventhub.eventhub_backend.payment.dto.request.CreatePaymentUrlRequest;
import com.eventhub.eventhub_backend.payment.dto.response.PaymentAttemptResponse;
import com.eventhub.eventhub_backend.payment.dto.response.PaymentResultResponse;
import com.eventhub.eventhub_backend.payment.dto.response.PaymentUrlResponse;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttempt;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttemptStatus;
import com.eventhub.eventhub_backend.payment.repository.PaymentAttemptRepository;
import com.eventhub.eventhub_backend.payment.service.VnpayPaymentService;
import com.eventhub.eventhub_backend.payment.service.settlement.PaymentSettlementService;
import com.eventhub.eventhub_backend.payment.service.settlement.SettlementOutcome;
import com.eventhub.eventhub_backend.refund.entity.Refund;
import com.eventhub.eventhub_backend.refund.repository.RefundRepository;
import com.eventhub.eventhub_backend.user.entity.Role;
import com.eventhub.eventhub_backend.user.service.CurrentUserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Tích hợp VNPay theo PaymentAttempt.
 *
 * <p>IPN là nguồn sự thật. Return URL chỉ là đường phụ khi IPN chưa tới (ví dụ máy dev không nhận được IPN).
 * Cả hai đi qua cùng một luồng idempotent, nên gọi lặp hay gọi cả hai đều chỉ phát vé một lần.
 */
@Slf4j
@Service
public class VnpayPaymentServiceImpl implements VnpayPaymentService {

    static final String PROVIDER = "VNPAY";
    private static final DateTimeFormatter VNP_DATE = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));
    private static final char[] TXN_REF_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();

    private final BookingRepository bookingRepository;
    private final PaymentAttemptRepository attemptRepository;
    private final RefundRepository refundRepository;
    private final PaymentSettlementService settlementService;
    private final VNPayConfig vnpayConfig;
    private final CurrentUserService currentUserService;

    /** Không tạo link mới khi chỗ giữ còn ít hơn mức này: khách khó trả kịp, dễ thành thanh toán trễ. */
    @Value("${eventhub.payment.min-remaining-hold:PT2M}")
    private Duration minRemainingHold = Duration.ofMinutes(2);

    public VnpayPaymentServiceImpl(BookingRepository bookingRepository,
                                   PaymentAttemptRepository attemptRepository,
                                   RefundRepository refundRepository,
                                   PaymentSettlementService settlementService,
                                   VNPayConfig vnpayConfig,
                                   CurrentUserService currentUserService) {
        this.bookingRepository = bookingRepository;
        this.attemptRepository = attemptRepository;
        this.refundRepository = refundRepository;
        this.settlementService = settlementService;
        this.vnpayConfig = vnpayConfig;
        this.currentUserService = currentUserService;
    }

    @Override
    @Transactional
    public PaymentUrlResponse createPaymentUrl(CreatePaymentUrlRequest request, String ipAddress) {
        Booking booking = bookingRepository.findByIdForUpdate(request.getBookingId())
                .orElseThrow(() -> new AppException(ErrorCode.BOOKING_NOT_FOUND));

        if (currentUserService.getCurrentUserRole() != Role.ADMIN
                && !currentUserService.getCurrentUserId().equals(booking.getCustomer().getId())) {
            throw new AppException(ErrorCode.UNAUTHORIZED);
        }
        if (booking.getStatus() != BookingStatus.PENDING_PAYMENT
                || booking.getTotalAmount() == null || booking.getTotalAmount().signum() <= 0) {
            throw new AppException(ErrorCode.BOOKING_NOT_PAYABLE);
        }
        Instant now = Instant.now();
        Instant expiresAt = booking.getHoldExpiresAt();
        if (expiresAt == null || Duration.between(now, expiresAt).compareTo(minRemainingHold) < 0) {
            throw new AppException(ErrorCode.PAYMENT_WINDOW_TOO_SHORT);
        }

        PaymentAttempt attempt = attemptRepository.save(PaymentAttempt.builder()
                .booking(booking)
                .provider(PROVIDER)
                .txnRef(newTxnRef())
                .amount(booking.getTotalAmount())
                .status(PaymentAttemptStatus.PENDING)
                .expiresAt(expiresAt)
                .build());

        Map<String, String> vnpParams = new HashMap<>();
        vnpParams.put("vnp_Version", VNPayConfig.VNP_VERSION);
        vnpParams.put("vnp_Command", VNPayConfig.VNP_COMMAND);
        vnpParams.put("vnp_TmnCode", vnpayConfig.getVnpTmnCode());
        vnpParams.put("vnp_Amount", String.valueOf(toVnpAmount(attempt.getAmount())));
        vnpParams.put("vnp_CurrCode", VNPayConfig.VNP_CURR_CODE);
        vnpParams.put("vnp_TxnRef", attempt.getTxnRef());
        vnpParams.put("vnp_OrderInfo", "Thanh toan ve EventHub - Ma don " + booking.getId());
        vnpParams.put("vnp_OrderType", VNPayConfig.VNP_ORDER_TYPE);
        vnpParams.put("vnp_Locale", VNPayConfig.VNP_LOCALE);
        vnpParams.put("vnp_ReturnUrl", withBookingId(vnpayConfig.getVnpReturnUrl(), booking.getId()));
        vnpParams.put("vnp_IpAddr", StringUtils.hasText(ipAddress) ? firstIp(ipAddress) : "127.0.0.1");
        // Lấy đúng createdAt của attempt: querydr/refund sau này phải gửi lại mốc này (vnp_TransactionDate).
        vnpParams.put("vnp_CreateDate", VNP_DATE.format(attempt.getCreatedAt() == null ? now : attempt.getCreatedAt()));
        // Một mốc duy nhất: link hết hạn đúng lúc chỗ giữ hết hạn, không phải "bây giờ + 15 phút".
        vnpParams.put("vnp_ExpireDate", VNP_DATE.format(expiresAt));
        if (StringUtils.hasText(request.getBankCode())) {
            vnpParams.put("vnp_BankCode", request.getBankCode().trim());
        }

        String paymentUrl = vnpayConfig.getVnpPayUrl() + "?" + buildQuery(vnpParams)
                + "&vnp_SecureHash=" + vnpayConfig.hashAllFields(vnpParams);
        try (LogContext.Scope ignored = LogContext.booking(booking.getId())) {
            log.info("Payment attempt {} created: amount={} expiresAt={}", attempt.getTxnRef(), attempt.getAmount(), expiresAt);
        }

        return PaymentUrlResponse.builder()
                .paymentUrl(paymentUrl)
                .bookingId(booking.getId())
                .provider(PROVIDER)
                .txnRef(attempt.getTxnRef())
                .expiresAt(expiresAt)
                .build();
    }

    @Override
    public PaymentResultResponse handleReturn(Map<String, String> queryParams) {
        if (!hasValidSignature(queryParams)) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
        Verdict verdict = process(queryParams);
        if (verdict.code() != IpnCode.OK && verdict.code() != IpnCode.ALREADY_PROCESSED) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
        SettlementOutcome outcome = verdict.outcome();
        return PaymentResultResponse.builder()
                .bookingId(outcome.bookingId())
                .txnRef(outcome.txnRef())
                .attemptStatus(outcome.attemptStatus())
                .bookingStatus(outcome.bookingStatus())
                .refundRequired(outcome.refundRequired())
                .build();
    }

    @Override
    public Map<String, String> handleIpn(Map<String, String> queryParams) {
        try {
            if (!hasValidSignature(queryParams)) {
                return IpnCode.INVALID_SIGNATURE.response();
            }
            return process(queryParams).code().response();
        } catch (Exception e) {
            // Không để lỗi nội bộ thành HTTP 500: trả 99 để VNPay gửi lại IPN sau.
            log.error("VNPay IPN processing failed for TxnRef {}", queryParams.get("vnp_TxnRef"), e);
            return IpnCode.UNKNOWN_ERROR.response();
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaymentAttemptResponse> getAttempts(String bookingId) {
        if (!bookingRepository.existsById(bookingId)) {
            throw new AppException(ErrorCode.BOOKING_NOT_FOUND);
        }
        // Một attempt có thể có yêu cầu bị từ chối và một yêu cầu sau đó: lấy yêu cầu mới nhất.
        Map<String, Refund> refundsByAttempt = refundRepository.findByBookingIdOrderByCreatedAtAsc(bookingId).stream()
                .filter(r -> r.getPaymentAttempt() != null)
                .collect(Collectors.toMap(r -> r.getPaymentAttempt().getId(), r -> r, (older, newer) -> newer));
        return attemptRepository.findByBookingIdOrderByCreatedAtAsc(bookingId).stream()
                .map(a -> toResponse(a, refundsByAttempt.get(a.getId())))
                .toList();
    }

    /** Luồng chung cho IPN và return URL, sau khi chữ ký đã hợp lệ. */
    private Verdict process(Map<String, String> params) {
        String txnRef = params.get("vnp_TxnRef");
        if (!StringUtils.hasText(txnRef)) {
            return new Verdict(IpnCode.ORDER_NOT_FOUND, null);
        }
        Optional<PaymentAttempt> found = attemptRepository.findByTxnRef(txnRef);
        if (found.isEmpty()) {
            if (!bookingRepository.existsById(txnRef)) {
                return new Verdict(IpnCode.ORDER_NOT_FOUND, null);
            }
            found = Optional.of(settlementService.adoptLegacyAttempt(txnRef, PROVIDER));
        }
        PaymentAttempt attempt = found.get();

        long expected = toVnpAmount(attempt.getAmount());
        long received;
        try {
            received = Long.parseLong(params.getOrDefault("vnp_Amount", ""));
        } catch (NumberFormatException e) {
            return new Verdict(IpnCode.INVALID_AMOUNT, null);
        }
        if (received != expected) {
            return new Verdict(IpnCode.INVALID_AMOUNT, null);
        }

        String raw = rawResponse(params);
        String responseCode = params.get("vnp_ResponseCode");
        String transactionStatus = params.get("vnp_TransactionStatus");
        boolean paid = "00".equals(responseCode) && (transactionStatus == null || "00".equals(transactionStatus));

        SettlementOutcome outcome = paid
                ? settlementService.settleSuccess(txnRef, PROVIDER, params.get("vnp_TransactionNo"), responseCode, raw, Instant.now())
                : settlementService.recordFailure(txnRef, responseCode, raw);
        return new Verdict(outcome.alreadyProcessed() ? IpnCode.ALREADY_PROCESSED : IpnCode.OK, outcome);
    }

    /** Chữ ký VNPay chỉ phủ các tham số vnp_* (trừ chính chữ ký); bỏ qua tham số khác như bookingId trên return URL. */
    private boolean hasValidSignature(Map<String, String> params) {
        String received = params.get("vnp_SecureHash");
        if (!StringUtils.hasText(received)) {
            return false;
        }
        Map<String, String> signed = new HashMap<>();
        params.forEach((k, v) -> {
            if (k.startsWith("vnp_") && !k.equals("vnp_SecureHash") && !k.equals("vnp_SecureHashType")) {
                signed.put(k, v);
            }
        });
        String expected = vnpayConfig.hashAllFields(signed);
        return StringUtils.hasText(expected) && MessageDigestCompare.equalsIgnoreCase(expected, received);
    }

    private static String rawResponse(Map<String, String> params) {
        return new TreeMap<>(params).entrySet().stream()
                .filter(e -> !e.getKey().equals("vnp_SecureHash"))
                .map(e -> e.getKey() + "=" + e.getValue())
                .collect(Collectors.joining("&"));
    }

    private static long toVnpAmount(BigDecimal amount) {
        return amount.multiply(BigDecimal.valueOf(100)).longValueExact();
    }

    private static String newTxnRef() {
        StringBuilder sb = new StringBuilder("EH");
        for (int i = 0; i < 18; i++) {
            sb.append(TXN_REF_ALPHABET[RANDOM.nextInt(TXN_REF_ALPHABET.length)]);
        }
        return sb.toString();
    }

    private static String withBookingId(String returnUrl, String bookingId) {
        return returnUrl + (returnUrl.contains("?") ? "&" : "?") + "bookingId="
                + URLEncoder.encode(bookingId, StandardCharsets.UTF_8);
    }

    private static String firstIp(String forwardedFor) {
        return forwardedFor.split(",")[0].trim();
    }

    private static String buildQuery(Map<String, String> params) {
        return new TreeMap<>(params).entrySet().stream()
                .filter(e -> StringUtils.hasText(e.getValue()))
                .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.US_ASCII) + "="
                        + URLEncoder.encode(e.getValue(), StandardCharsets.US_ASCII))
                .collect(Collectors.joining("&"));
    }

    private static PaymentAttemptResponse toResponse(PaymentAttempt a, Refund refund) {
        return PaymentAttemptResponse.builder()
                .id(a.getId())
                .bookingId(a.getBooking().getId())
                .provider(a.getProvider())
                .txnRef(a.getTxnRef())
                .amount(a.getAmount())
                .status(a.getStatus())
                .expiresAt(a.getExpiresAt())
                .providerTransactionId(a.getProviderTransactionId())
                .providerResponseCode(a.getProviderResponseCode())
                .completedAt(a.getCompletedAt())
                .createdAt(a.getCreatedAt())
                .refund(refund == null ? null : PaymentAttemptResponse.RefundInfo.builder()
                        .id(refund.getId())
                        .amount(refund.getAmount())
                        .reason(refund.getReason())
                        .status(refund.getStatus())
                        .createdAt(refund.getCreatedAt())
                        .build())
                .build();
    }

    private record Verdict(IpnCode code, SettlementOutcome outcome) {
    }

    /** Mã phản hồi IPN theo tài liệu VNPay. */
    enum IpnCode {
        OK("00", "Confirm Success"),
        ORDER_NOT_FOUND("01", "Order not Found"),
        ALREADY_PROCESSED("02", "Order already confirmed"),
        INVALID_AMOUNT("04", "Invalid Amount"),
        INVALID_SIGNATURE("97", "Invalid Checksum"),
        UNKNOWN_ERROR("99", "Unknow error");

        private final String rspCode;
        private final String message;

        IpnCode(String rspCode, String message) {
            this.rspCode = rspCode;
            this.message = message;
        }

        Map<String, String> response() {
            return Map.of("RspCode", rspCode, "Message", message);
        }
    }

    /** So sánh hằng thời gian để không lộ thông tin qua thời gian phản hồi. */
    private static final class MessageDigestCompare {
        static boolean equalsIgnoreCase(String a, String b) {
            return java.security.MessageDigest.isEqual(
                    a.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII),
                    b.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII));
        }
    }
}
