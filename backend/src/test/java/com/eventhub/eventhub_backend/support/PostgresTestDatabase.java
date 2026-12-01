package com.eventhub.eventhub_backend.support;

import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * PostgreSQL thật cho test tích hợp/đồng thời. Thứ tự ưu tiên:
 * <ol>
 *   <li>Biến môi trường {@code EVENTHUB_CONCURRENCY_JDBC_URL/USERNAME/PASSWORD} (DB localhost tên eventhub_concurrency*).</li>
 *   <li>Testcontainers: tự dựng {@code postgres:16-alpine} nếu máy có Docker. Một container dùng chung cho cả lần chạy.</li>
 *   <li>Không có cả hai: test được bỏ qua (xem {@link EnabledIfPostgresAvailable}).</li>
 * </ol>
 * Đặt {@code EVENTHUB_REQUIRE_POSTGRES_TESTS=true} (CI) để biến "bỏ qua" thành lỗi.
 */
public final class PostgresTestDatabase {

    private static final String URL_ENV = "EVENTHUB_CONCURRENCY_JDBC_URL";
    private static final String SAFE_URL = "jdbc:postgresql://(?:localhost|127\\.0\\.0\\.1):\\d+/eventhub_concurrency[a-zA-Z0-9_]*";

    private static PostgreSQLContainer<?> container;

    private PostgresTestDatabase() {
    }

    public record Connection(String url, String username, String password) {
        /** URL trỏ tới một schema riêng (Flyway tự tạo), để test không đụng dữ liệu của nhau. */
        public String urlWithSchema(String schema) {
            return url + (url.contains("?") ? "&" : "?") + "currentSchema=" + schema;
        }
    }

    public static boolean isAvailable() {
        return hasEnvDatabase() || dockerAvailable();
    }

    public static synchronized Connection get() {
        if (hasEnvDatabase()) {
            String url = System.getenv(URL_ENV);
            if (!url.matches(SAFE_URL)) {
                throw new IllegalArgumentException("Cần PostgreSQL localhost riêng tên eventhub_concurrency*; test tạo/xóa dữ liệu");
            }
            return new Connection(url, System.getenv("EVENTHUB_CONCURRENCY_USERNAME"), System.getenv("EVENTHUB_CONCURRENCY_PASSWORD"));
        }
        if (container == null) {
            container = new PostgreSQLContainer<>("postgres:16-alpine")
                    .withDatabaseName("eventhub_concurrency_test")
                    .withUsername("eventhub_test")
                    .withPassword("eventhub_test");
            container.start(); // Ryuk của Testcontainers dọn container khi JVM thoát.
        }
        return new Connection(container.getJdbcUrl(), container.getUsername(), container.getPassword());
    }

    private static boolean hasEnvDatabase() {
        String url = System.getenv(URL_ENV);
        return url != null && !url.isBlank();
    }

    private static boolean dockerAvailable() {
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (Throwable e) {
            return false;
        }
    }
}
