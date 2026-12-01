package com.eventhub.eventhub_backend.db;

import com.eventhub.eventhub_backend.config.BookingScheduler;
import com.eventhub.eventhub_backend.config.EventScheduler;
import com.eventhub.eventhub_backend.config.WaitlistScheduler;
import com.eventhub.eventhub_backend.support.EnabledIfPostgresAvailable;
import com.eventhub.eventhub_backend.support.PostgresTestDatabase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tiêu chí nghiệm thu 1.1: schema trống + Flyway dựng đủ bảng, Hibernate {@code validate} pass,
 * seed demo nạp được, và ràng buộc DB chặn bán vượt.
 * Chạy trong schema riêng {@value #SCHEMA} để không đụng dữ liệu test đồng thời.
 */
@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "spring.flyway.locations=classpath:db/migration,classpath:db/seed",
        "spring.flyway.default-schema=" + FlywayMigrationTest.SCHEMA,
        "spring.flyway.schemas=" + FlywayMigrationTest.SCHEMA,
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.jpa.properties.hibernate.default_schema=" + FlywayMigrationTest.SCHEMA,
        "spring.datasource.driver-class-name=org.postgresql.Driver"
})
@EnabledIfPostgresAvailable
class FlywayMigrationTest {

    static final String SCHEMA = "flyway_migration_it";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        PostgresTestDatabase.Connection db = PostgresTestDatabase.get();
        registry.add("spring.datasource.url", () -> db.urlWithSchema(SCHEMA));
        registry.add("spring.datasource.username", db::username);
        registry.add("spring.datasource.password", db::password);
    }

    @Autowired JdbcTemplate jdbc;
    @MockitoBean BookingScheduler bookingScheduler;
    @MockitoBean EventScheduler eventScheduler;
    @MockitoBean WaitlistScheduler waitlistScheduler;

    @Test
    void migrationsCreateSchemaThatMatchesEntitiesAndLoadSeed() {
        // Context đã khởi động với ddl-auto=validate nghĩa là entity khớp schema do Flyway tạo.
        List<String> applied = jdbc.queryForList(
                "select coalesce(version, description) from " + SCHEMA + ".flyway_schema_history where success order by installed_rank",
                String.class);
        assertThat(applied).contains("1", "2", "seed demo");

        Integer events = jdbc.queryForObject("select count(*) from " + SCHEMA + ".events", Integer.class);
        assertThat(events).isPositive();
    }

    @Test
    void databaseRejectsSellingMoreThanQuantity() {
        String typeId = jdbc.queryForObject("select id from " + SCHEMA + ".ticket_types limit 1", String.class);
        assertThatThrownBy(() -> jdbc.update(
                "update " + SCHEMA + ".ticket_types set sold_quantity = quantity + 1 where id = ?", typeId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_ticket_types_sold_not_over_quantity");
    }
}
