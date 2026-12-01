package com.eventhub.eventhub_backend.db;

import com.eventhub.eventhub_backend.support.EnabledIfPostgresAvailable;
import com.eventhub.eventhub_backend.support.PostgresTestDatabase;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V5 trên dữ liệu có sẵn: vé phát hành trước giai đoạn 3 (mã "EVH-<bookingId>-<n>", QR không ký) được cấp mã
 * ngẫu nhiên mới, có mã rút gọn, và cột qr_payload cũ bị bỏ.
 */
@EnabledIfPostgresAvailable
class TicketCodeMigrationTest {

    private static final String SCHEMA = "ticket_code_migration_it";

    @Test
    void legacyGuessableTicketCodesAreReplacedByRandomCodes() {
        PostgresTestDatabase.Connection db = PostgresTestDatabase.get();
        DriverManagerDataSource dataSource = new DriverManagerDataSource(db.urlWithSchema(SCHEMA), db.username(), db.password());
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("drop schema if exists " + SCHEMA + " cascade");

        Flyway.configure().dataSource(dataSource).schemas(SCHEMA).defaultSchema(SCHEMA)
                .locations("classpath:db/migration").target("4").load().migrate();
        jdbc.update("insert into users (id, email, password, full_name, role, status, created_at, updated_at) "
                + "values ('u1', 'legacy@example.test', 'x', 'Legacy', 'CUSTOMER', 'ACTIVE', now(), now())");
        jdbc.update("insert into events (id, title, location, start_at, end_at, status, organizer_id, created_at, updated_at) "
                + "values ('e1', 'Legacy', 'Hall', now(), now() + interval '2 hours', 'PUBLISHED', 'u1', now(), now())");
        jdbc.update("insert into ticket_types (id, event_id, name, price, quantity, sold_quantity, created_at, updated_at) "
                + "values ('t1', 'e1', 'GA', 10, 10, 2, now(), now())");
        jdbc.update("insert into bookings (id, customer_id, total_amount, status, hold_expires_at, created_at, updated_at) "
                + "values ('b1', 'u1', 20, 'CONFIRMED', now(), now(), now())");
        for (int i = 1; i <= 2; i++) {
            jdbc.update("insert into issued_tickets (id, booking_id, customer_id, ticket_type_id, ticket_code, qr_payload, status, created_at, updated_at) "
                    + "values (?, 'b1', 'u1', 't1', ?, ?, 'VALID', now(), now())", "k" + i, "EVH-b1-" + i, "EVENTHUB|TICKET|EVH-b1-" + i);
        }

        Flyway.configure().dataSource(dataSource).schemas(SCHEMA).defaultSchema(SCHEMA)
                .locations("classpath:db/migration").load().migrate();

        List<Map<String, Object>> rows = jdbc.queryForList("select ticket_code, short_code, qr_version from issued_tickets order by id");
        assertThat(rows).hasSize(2);
        assertThat(rows).allSatisfy(row -> {
            String code = (String) row.get("ticket_code");
            assertThat(code).matches("[0-9A-F]{32}").doesNotStartWith("EVH");
            assertThat(row.get("short_code")).isEqualTo(code.substring(0, 10));
            assertThat(row.get("qr_version")).isEqualTo(1);
        });
        assertThat(rows.get(0).get("ticket_code")).isNotEqualTo(rows.get(1).get("ticket_code"));
        assertThat(jdbc.queryForObject("select count(*) from information_schema.columns where table_schema = ? "
                + "and table_name = 'issued_tickets' and column_name = 'qr_payload'", Integer.class, SCHEMA)).isZero();
        jdbc.execute("drop schema " + SCHEMA + " cascade");
    }
}
