package com.eventhub.eventhub_backend.payment.gateway;

import com.eventhub.eventhub_backend.payment.config.VNPayConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Chữ ký và cách đọc phản hồi querydr/refund theo đúng thứ tự trường của VNPay. */
class VnpayApiClientTest {

    private static final List<String> QUERY_FIELDS = List.of("vnp_ResponseId", "vnp_Command", "vnp_ResponseCode", "vnp_Message",
            "vnp_TmnCode", "vnp_TxnRef", "vnp_Amount", "vnp_BankCode", "vnp_PayDate", "vnp_TransactionNo",
            "vnp_TransactionType", "vnp_TransactionStatus", "vnp_OrderInfo", "vnp_PromotionCode", "vnp_PromotionAmount");
    private static final List<String> REFUND_FIELDS = QUERY_FIELDS.subList(0, 13);

    private VnpayApiClient client;

    @BeforeEach
    void setUp() {
        VNPayConfig config = new VNPayConfig();
        ReflectionTestUtils.setField(config, "vnpTmnCode", "TESTTMN1");
        ReflectionTestUtils.setField(config, "vnpHashSecret", "TEST_ONLY_VNPAY_HASH_SECRET_0000");
        client = new VnpayApiClient(config, "http://127.0.0.1:9/never-called", "127.0.0.1");
    }

    @Test
    void signsPipeJoinedFieldsInGivenOrder() {
        String a = client.sign(List.of("1", "2.1.0", "querydr"));
        String b = client.sign(List.of("2.1.0", "1", "querydr"));
        assertEquals(128, a.length());
        assertNotEquals(a, b, "Thứ tự trường là một phần của chữ ký");
        assertEquals(client.sign(List.of("1", "", "x")), client.sign(java.util.Arrays.asList("1", null, "x")));
    }

    @Test
    void parsesPaidQueryResponse() {
        Map<String, Object> response = signed(QUERY_FIELDS, Map.of("vnp_ResponseCode", "00", "vnp_TransactionStatus", "00",
                "vnp_Amount", "2000000", "vnp_TransactionNo", "14001234", "vnp_PayDate", "20261201103000"));
        GatewayQueryResult result = client.parseQuery(response);
        assertEquals(GatewayQueryResult.Status.PAID, result.status());
        assertEquals(0, new BigDecimal("20000").compareTo(result.amount()));
        assertEquals("14001234", result.transactionNo());
        assertNotNull(result.paidAt());
    }

    @Test
    void mapsQueryStatuses() {
        assertEquals(GatewayQueryResult.Status.PENDING, client.parseQuery(signed(QUERY_FIELDS,
                Map.of("vnp_ResponseCode", "00", "vnp_TransactionStatus", "01"))).status());
        assertEquals(GatewayQueryResult.Status.FAILED, client.parseQuery(signed(QUERY_FIELDS,
                Map.of("vnp_ResponseCode", "00", "vnp_TransactionStatus", "02"))).status());
        assertEquals(GatewayQueryResult.Status.NOT_FOUND, client.parseQuery(signed(QUERY_FIELDS,
                Map.of("vnp_ResponseCode", "91"))).status());
        assertEquals(GatewayQueryResult.Status.ERROR, client.parseQuery(signed(QUERY_FIELDS,
                Map.of("vnp_ResponseCode", "99"))).status());
    }

    @Test
    void rejectsTamperedQueryResponse() {
        Map<String, Object> response = signed(QUERY_FIELDS, Map.of("vnp_ResponseCode", "00", "vnp_TransactionStatus", "00",
                "vnp_Amount", "2000000"));
        response.put("vnp_Amount", "100");
        assertEquals(GatewayQueryResult.Status.ERROR, client.parseQuery(response).status());
    }

    @Test
    void mapsRefundResponses() {
        assertEquals(GatewayRefundResult.Status.SUCCEEDED, client.parseRefund(signed(REFUND_FIELDS,
                Map.of("vnp_ResponseCode", "00", "vnp_TransactionNo", "RF1"))).status());
        assertEquals(GatewayRefundResult.Status.ERROR, client.parseRefund(signed(REFUND_FIELDS,
                Map.of("vnp_ResponseCode", "94"))).status());
        assertEquals(GatewayRefundResult.Status.REJECTED, client.parseRefund(signed(REFUND_FIELDS,
                Map.of("vnp_ResponseCode", "02"))).status());
    }

    @Test
    void networkFailureIsReportedAsErrorNotException() {
        var attempt = com.eventhub.eventhub_backend.payment.entity.PaymentAttempt.builder()
                .txnRef("EHTEST").amount(new BigDecimal("20000")).provider("VNPAY").build();
        assertEquals(GatewayQueryResult.Status.ERROR, client.query(attempt).status());
        assertEquals(GatewayRefundResult.Status.ERROR, client.refund(attempt, new BigDecimal("20000"), "req1", "test").status());
    }

    private Map<String, Object> signed(List<String> fields, Map<String, String> values) {
        Map<String, Object> response = new HashMap<>();
        response.put("vnp_ResponseId", "resp-1");
        response.put("vnp_Command", "querydr");
        response.put("vnp_TmnCode", "TESTTMN1");
        response.put("vnp_TxnRef", "EHTEST");
        response.put("vnp_Message", "msg");
        response.putAll(values);
        response.put("vnp_SecureHash", client.sign(fields.stream().map(f -> {
            Object v = response.get(f);
            return v == null ? "" : v.toString();
        }).toList()));
        return response;
    }
}
