package com.eventhub.eventhub_backend.payment.gateway;

import com.eventhub.eventhub_backend.payment.config.VNPayConfig;
import com.eventhub.eventhub_backend.payment.entity.PaymentAttempt;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Gọi API merchant của VNPay (querydr, refund). Chữ ký là HMAC-SHA512 trên các trường nối bằng "|"
 * theo đúng thứ tự tài liệu VNPay quy định cho từng lệnh, khác với chữ ký trên URL thanh toán.
 */
@Slf4j
@Component
// Chưa cấu hình mã merchant thì không có cổng: đối soát/hoàn tự động tắt, hoàn tiền chờ admin làm tay.
@ConditionalOnExpression("'${vnpay.tmn-code:}' != ''")
public class VnpayApiClient implements PaymentGateway {

    public static final String PROVIDER = "VNPAY";
    static final DateTimeFormatter VNP_DATE = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
            .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));
    private static final SecureRandom RANDOM = new SecureRandom();

    private final VNPayConfig config;
    private final RestClient restClient;
    private final String apiUrl;
    private final String serverIp;

    public VnpayApiClient(VNPayConfig config,
                          @Value("${vnpay.api-url:https://sandbox.vnpayment.vn/merchant_webapi/api/transaction}") String apiUrl,
                          @Value("${vnpay.server-ip:127.0.0.1}") String serverIp) {
        this.config = config;
        this.apiUrl = apiUrl;
        this.serverIp = serverIp;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5_000);
        factory.setReadTimeout(20_000);
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public String provider() {
        return PROVIDER;
    }

    @Override
    public GatewayQueryResult query(PaymentAttempt attempt) {
        String requestId = newRequestId();
        String createDate = VNP_DATE.format(Instant.now());
        String orderInfo = "Doi soat " + attempt.getTxnRef();
        Map<String, String> body = new LinkedHashMap<>();
        body.put("vnp_RequestId", requestId);
        body.put("vnp_Version", VNPayConfig.VNP_VERSION);
        body.put("vnp_Command", "querydr");
        body.put("vnp_TmnCode", config.getVnpTmnCode());
        body.put("vnp_TxnRef", attempt.getTxnRef());
        body.put("vnp_OrderInfo", orderInfo);
        body.put("vnp_TransactionDate", transactionDate(attempt));
        body.put("vnp_CreateDate", createDate);
        body.put("vnp_IpAddr", serverIp);
        body.put("vnp_SecureHash", sign(List.of(requestId, VNPayConfig.VNP_VERSION, "querydr", config.getVnpTmnCode(),
                attempt.getTxnRef(), body.get("vnp_TransactionDate"), createDate, serverIp, orderInfo)));

        Map<String, Object> response;
        try {
            response = post(body);
        } catch (Exception e) {
            log.warn("VNPay querydr failed for {}: {}", attempt.getTxnRef(), e.getMessage());
            return GatewayQueryResult.error("Không gọi được VNPay: " + e.getMessage());
        }
        return parseQuery(response);
    }

    GatewayQueryResult parseQuery(Map<String, Object> response) {
        String raw = raw(response);
        String responseCode = str(response, "vnp_ResponseCode");
        if (!verify(response, List.of("vnp_ResponseId", "vnp_Command", "vnp_ResponseCode", "vnp_Message", "vnp_TmnCode",
                "vnp_TxnRef", "vnp_Amount", "vnp_BankCode", "vnp_PayDate", "vnp_TransactionNo", "vnp_TransactionType",
                "vnp_TransactionStatus", "vnp_OrderInfo", "vnp_PromotionCode", "vnp_PromotionAmount"))) {
            return new GatewayQueryResult(GatewayQueryResult.Status.ERROR, null, null, responseCode, null,
                    "Chữ ký phản hồi querydr không hợp lệ", raw);
        }
        if ("91".equals(responseCode)) {
            return new GatewayQueryResult(GatewayQueryResult.Status.NOT_FOUND, null, null, responseCode, null,
                    str(response, "vnp_Message"), raw);
        }
        if (!"00".equals(responseCode)) {
            return new GatewayQueryResult(GatewayQueryResult.Status.ERROR, null, null, responseCode, null,
                    "VNPay trả mã " + responseCode + ": " + str(response, "vnp_Message"), raw);
        }
        String transactionStatus = str(response, "vnp_TransactionStatus");
        GatewayQueryResult.Status status = switch (transactionStatus == null ? "" : transactionStatus) {
            // 05/06: giao dịch đã trả và đang được hoàn ở phía VNPay; về tiền vẫn là đã trả.
            case "00", "05", "06" -> GatewayQueryResult.Status.PAID;
            case "02", "04" -> GatewayQueryResult.Status.FAILED;
            default -> GatewayQueryResult.Status.PENDING;
        };
        String message = switch (transactionStatus == null ? "" : transactionStatus) {
            case "07" -> "VNPay nghi ngờ gian lận, cần kiểm tra tay";
            case "05", "06" -> "VNPay báo giao dịch đang được hoàn";
            default -> str(response, "vnp_Message");
        };
        return new GatewayQueryResult(status, fromVnpAmount(str(response, "vnp_Amount")), str(response, "vnp_TransactionNo"),
                responseCode, parseDate(str(response, "vnp_PayDate")), message, raw);
    }

    @Override
    public GatewayRefundResult refund(PaymentAttempt attempt, BigDecimal amount, String requestId, String createdBy) {
        String createDate = VNP_DATE.format(Instant.now());
        // 02: hoàn toàn phần, 03: hoàn một phần.
        String transactionType = amount.compareTo(attempt.getAmount()) >= 0 ? "02" : "03";
        String vnpAmount = String.valueOf(toVnpAmount(amount));
        String transactionNo = attempt.getProviderTransactionId() == null ? "" : attempt.getProviderTransactionId();
        String orderInfo = "Hoan tien " + attempt.getTxnRef();
        String by = createdBy == null || createdBy.isBlank() ? "eventhub" : createdBy;
        Map<String, String> body = new LinkedHashMap<>();
        body.put("vnp_RequestId", requestId);
        body.put("vnp_Version", VNPayConfig.VNP_VERSION);
        body.put("vnp_Command", "refund");
        body.put("vnp_TmnCode", config.getVnpTmnCode());
        body.put("vnp_TransactionType", transactionType);
        body.put("vnp_TxnRef", attempt.getTxnRef());
        body.put("vnp_Amount", vnpAmount);
        body.put("vnp_TransactionNo", transactionNo);
        body.put("vnp_TransactionDate", transactionDate(attempt));
        body.put("vnp_CreateBy", by);
        body.put("vnp_CreateDate", createDate);
        body.put("vnp_IpAddr", serverIp);
        body.put("vnp_OrderInfo", orderInfo);
        body.put("vnp_SecureHash", sign(List.of(requestId, VNPayConfig.VNP_VERSION, "refund", config.getVnpTmnCode(),
                transactionType, attempt.getTxnRef(), vnpAmount, transactionNo, body.get("vnp_TransactionDate"), by,
                createDate, serverIp, orderInfo)));

        Map<String, Object> response;
        try {
            response = post(body);
        } catch (Exception e) {
            log.warn("VNPay refund failed for {}: {}", attempt.getTxnRef(), e.getMessage());
            return GatewayRefundResult.error("Không gọi được VNPay: " + e.getMessage());
        }
        return parseRefund(response);
    }

    GatewayRefundResult parseRefund(Map<String, Object> response) {
        String responseCode = str(response, "vnp_ResponseCode");
        String message = str(response, "vnp_Message");
        if (!verify(response, List.of("vnp_ResponseId", "vnp_Command", "vnp_ResponseCode", "vnp_Message", "vnp_TmnCode",
                "vnp_TxnRef", "vnp_Amount", "vnp_BankCode", "vnp_PayDate", "vnp_TransactionNo", "vnp_TransactionType",
                "vnp_TransactionStatus", "vnp_OrderInfo"))) {
            return new GatewayRefundResult(GatewayRefundResult.Status.ERROR, null, responseCode, "Chữ ký phản hồi refund không hợp lệ");
        }
        return switch (responseCode == null ? "" : responseCode) {
            case "00" -> new GatewayRefundResult(GatewayRefundResult.Status.SUCCEEDED, str(response, "vnp_TransactionNo"), responseCode, message);
            // 94: đang có yêu cầu trùng; 99/75: lỗi tạm thời phía cổng/ngân hàng. Thử lại sau.
            case "94", "99", "75" -> new GatewayRefundResult(GatewayRefundResult.Status.ERROR, null, responseCode, message);
            default -> new GatewayRefundResult(GatewayRefundResult.Status.REJECTED, null, responseCode,
                    "VNPay từ chối hoàn (" + responseCode + "): " + message);
        };
    }

    private Map<String, Object> post(Map<String, String> body) {
        @SuppressWarnings("unchecked")
        Map<String, Object> response = restClient.post()
                .uri(apiUrl)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(Map.class);
        if (response == null) {
            throw new IllegalStateException("empty response");
        }
        return response;
    }

    /** vnp_TransactionDate phải bằng vnp_CreateDate của link thanh toán; link tạo từ createdAt của attempt. */
    private static String transactionDate(PaymentAttempt attempt) {
        return VNP_DATE.format(attempt.getCreatedAt() == null ? Instant.now() : attempt.getCreatedAt());
    }

    String sign(List<String> values) {
        return config.hmacSHA512(config.getVnpHashSecret(), values.stream()
                .map(v -> v == null ? "" : v)
                .collect(Collectors.joining("|")));
    }

    private boolean verify(Map<String, Object> response, List<String> fields) {
        String received = str(response, "vnp_SecureHash");
        if (received == null || received.isBlank()) {
            return false;
        }
        String expected = sign(fields.stream().map(f -> str(response, f)).toList());
        return MessageDigest.isEqual(expected.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII),
                received.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII));
    }

    private static String str(Map<String, Object> map, String key) {
        Object value = map.get(key);
        return value == null ? null : value.toString();
    }

    private static String raw(Map<String, Object> response) {
        return new TreeMap<>(response).entrySet().stream()
                .filter(e -> !e.getKey().equals("vnp_SecureHash"))
                .map(e -> e.getKey() + "=" + e.getValue())
                .collect(Collectors.joining("&"));
    }

    private static long toVnpAmount(BigDecimal amount) {
        return amount.multiply(BigDecimal.valueOf(100)).setScale(0, RoundingMode.DOWN).longValueExact();
    }

    private static BigDecimal fromVnpAmount(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(value.trim()).movePointLeft(2);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Instant parseDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(value.trim(), DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                    .atZone(ZoneId.of("Asia/Ho_Chi_Minh")).toInstant();
        } catch (Exception e) {
            return null;
        }
    }

    private static String newRequestId() {
        return Long.toString(Math.abs(RANDOM.nextLong()), 36) + Long.toString(System.currentTimeMillis(), 36);
    }
}
