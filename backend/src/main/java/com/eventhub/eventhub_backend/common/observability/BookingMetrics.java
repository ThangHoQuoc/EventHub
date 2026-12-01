package com.eventhub.eventhub_backend.common.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Bộ đếm nghiệp vụ cho luồng đặt vé và thanh toán (mục 1.6), xem tại {@code /actuator/metrics/<tên>}.
 *
 * <p>Đếm sau khi transaction commit: một lần đặt vé bị rollback không được tính là "đã tạo".
 * Ngoài transaction thì đếm ngay.
 */
@Component
public class BookingMetrics {

    public static final String CREATED = "eventhub.booking.created";
    public static final String REJECTED = "eventhub.booking.rejected";
    public static final String EXPIRED = "eventhub.booking.expired";
    public static final String CANCELLED = "eventhub.booking.cancelled";
    public static final String PAYMENT_SETTLED = "eventhub.payment.settled";

    private final MeterRegistry registry;

    public BookingMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    /** @param free đơn 0đ (xác nhận ngay) hay đơn cần thanh toán; @param fromWaitlist đặt từ lời mời waitlist */
    public void bookingCreated(boolean free, boolean fromWaitlist) {
        afterCommit(() -> Counter.builder(CREATED)
                .description("Đơn đặt vé đã tạo")
                .tag("type", free ? "free" : "paid")
                .tag("source", fromWaitlist ? "waitlist" : "direct")
                .register(registry).increment());
    }

    /** Đặt vé bị từ chối theo nghiệp vụ, theo mã lỗi (hết vé, ngoài cửa sổ bán, vượt giới hạn...). */
    public void bookingRejected(String reason) {
        Counter.builder(REJECTED)
                .description("Yêu cầu đặt vé bị từ chối theo nghiệp vụ")
                .tag("reason", reason)
                .register(registry).increment();
    }

    public void bookingsExpired(int count) {
        if (count > 0) {
            afterCommit(() -> Counter.builder(EXPIRED)
                    .description("Đơn hết hạn giữ chỗ mà chưa thanh toán")
                    .register(registry).increment(count));
        }
    }

    public void bookingCancelled() {
        afterCommit(() -> Counter.builder(CANCELLED)
                .description("Đơn chờ thanh toán do khách tự hủy")
                .register(registry).increment());
    }

    /** Kết quả một lần ghi nhận thanh toán từ cổng (IPN, trang trả về, đối soát), theo trạng thái attempt. */
    public void paymentSettled(String result, boolean duplicate) {
        afterCommit(() -> Counter.builder(PAYMENT_SETTLED)
                .description("Kết quả ghi nhận thanh toán từ cổng")
                .tag("result", result)
                .tag("duplicate", Boolean.toString(duplicate))
                .register(registry).increment());
    }

    private static void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
