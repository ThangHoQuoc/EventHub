package com.eventhub.eventhub_backend.support;

import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;

/**
 * Redis thật cho test: {@code EVENTHUB_TEST_REDIS_HOST/PORT} nếu có, không thì Testcontainers {@code redis:7-alpine}.
 * Dùng với {@code @ExtendWith(RedisTestServer.Condition.class)}.
 */
public final class RedisTestServer {

    public record Address(String host, int port) {
        public String redisUrl() {
            return "redis://" + host + ":" + port;
        }
    }

    private static GenericContainer<?> container;

    private RedisTestServer() {
    }

    public static boolean isAvailable() {
        if (System.getenv("EVENTHUB_TEST_REDIS_HOST") != null) return true;
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (Throwable e) {
            return false;
        }
    }

    public static synchronized Address get() {
        String host = System.getenv("EVENTHUB_TEST_REDIS_HOST");
        if (host != null) {
            String port = System.getenv("EVENTHUB_TEST_REDIS_PORT");
            return new Address(host, port == null ? 6379 : Integer.parseInt(port));
        }
        if (container == null) {
            container = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
            container.start();
        }
        return new Address(container.getHost(), container.getMappedPort(6379));
    }

    public static class Condition implements ExecutionCondition {
        @Override
        public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
            if (isAvailable()) return ConditionEvaluationResult.enabled("Redis available");
            if ("true".equalsIgnoreCase(System.getenv("EVENTHUB_REQUIRE_REDIS_TESTS"))) {
                throw new IllegalStateException("EVENTHUB_REQUIRE_REDIS_TESTS=true nhưng không có Redis");
            }
            return ConditionEvaluationResult.disabled("Không có Redis: đặt EVENTHUB_TEST_REDIS_HOST hoặc cài Docker");
        }
    }
}
