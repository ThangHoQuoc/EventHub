package com.eventhub.eventhub_backend.support;

import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.ExtensionContext;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Chạy test khi có PostgreSQL thật (biến môi trường hoặc Docker); xem {@link PostgresTestDatabase}. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@ExtendWith(EnabledIfPostgresAvailable.Condition.class)
public @interface EnabledIfPostgresAvailable {

    class Condition implements ExecutionCondition {
        @Override
        public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
            if (PostgresTestDatabase.isAvailable()) {
                return ConditionEvaluationResult.enabled("PostgreSQL available");
            }
            if ("true".equalsIgnoreCase(System.getenv("EVENTHUB_REQUIRE_POSTGRES_TESTS"))) {
                throw new IllegalStateException("EVENTHUB_REQUIRE_POSTGRES_TESTS=true nhưng không có PostgreSQL (biến môi trường hoặc Docker)");
            }
            return ConditionEvaluationResult.disabled("Không có PostgreSQL: đặt EVENTHUB_CONCURRENCY_JDBC_URL hoặc cài Docker");
        }
    }
}
