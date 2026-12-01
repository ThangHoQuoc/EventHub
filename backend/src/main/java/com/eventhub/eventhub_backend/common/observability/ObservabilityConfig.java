package com.eventhub.eventhub_backend.common.observability;

import org.slf4j.MDC;
import org.springframework.boot.task.ThreadPoolTaskSchedulerCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ObservabilityConfig {

    /**
     * Mỗi lượt chạy của job định kỳ cũng có một id riêng (tiền tố {@code job-}), để log của một lượt hết hạn
     * đơn hay đối soát gom lại được như log của một request.
     */
    @Bean
    ThreadPoolTaskSchedulerCustomizer jobRunIdCustomizer() {
        return scheduler -> scheduler.setTaskDecorator(task -> () -> {
            MDC.put(LogContext.REQUEST_ID, "job-" + LogContext.newId());
            try {
                task.run();
            } finally {
                MDC.remove(LogContext.REQUEST_ID);
                MDC.remove(LogContext.BOOKING_ID);
            }
        });
    }
}
