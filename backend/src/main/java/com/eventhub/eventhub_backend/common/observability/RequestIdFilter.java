package com.eventhub.eventhub_backend.common.observability;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.regex.Pattern;

/**
 * Gắn một {@code requestId} cho mỗi request (mục 1.6): nhận từ header {@code X-Request-Id} nếu hợp lệ,
 * không thì tự sinh. Id được đưa vào MDC để mọi dòng log của request mang cùng id, và trả lại trong
 * header phản hồi để khách hàng hoặc CSKH báo lại khi có lỗi.
 *
 * <p>Chạy trước Spring Security, nên cả request bị từ chối 401/403 cũng có id.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Request-Id";

    /** Chỉ nhận id ngắn, ký tự an toàn: không để client chèn xuống dòng hay chuỗi dài vào log. */
    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9._-]{8,64}");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String incoming = request.getHeader(HEADER);
        String requestId = incoming != null && SAFE_ID.matcher(incoming).matches() ? incoming : LogContext.newId();
        response.setHeader(HEADER, requestId);
        MDC.put(LogContext.REQUEST_ID, requestId);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(LogContext.REQUEST_ID);
            MDC.remove(LogContext.BOOKING_ID);
        }
    }
}
