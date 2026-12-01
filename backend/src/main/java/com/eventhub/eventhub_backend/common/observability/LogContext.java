package com.eventhub.eventhub_backend.common.observability;

import org.slf4j.MDC;

import java.util.UUID;

/**
 * Tên các khóa MDC dùng chung. Log dạng chữ in chúng trong ngoặc vuông; log JSON (profile prod, demo)
 * đưa chúng thành trường riêng, nên lọc được theo {@code requestId} hoặc {@code bookingId}.
 */
public final class LogContext {

    public static final String REQUEST_ID = "requestId";
    public static final String BOOKING_ID = "bookingId";

    private LogContext() {
    }

    public static String newId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    /**
     * Gắn bookingId cho các dòng log tiếp theo trong luồng hiện tại, đến khi đóng. Dùng với try-with-resources;
     * khi đóng sẽ trả lại giá trị cũ (nếu có), nên lồng nhau vẫn đúng.
     */
    public static Scope booking(String bookingId) {
        String previous = MDC.get(BOOKING_ID);
        if (bookingId != null) {
            MDC.put(BOOKING_ID, bookingId);
        }
        return () -> {
            if (previous == null) {
                MDC.remove(BOOKING_ID);
            } else {
                MDC.put(BOOKING_ID, previous);
            }
        };
    }

    @FunctionalInterface
    public interface Scope extends AutoCloseable {
        @Override
        void close();
    }
}
