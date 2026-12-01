-- Mục 4.1: giới hạn vé mỗi khách cho từng sự kiện. Sự kiện hiện có nhận mặc định 10.
ALTER TABLE events
    ADD COLUMN max_tickets_per_customer integer NOT NULL DEFAULT 10;

ALTER TABLE events
    ADD CONSTRAINT ck_events_max_tickets_per_customer CHECK (max_tickets_per_customer BETWEEN 1 AND 100);

-- Kiểm tra "1 đơn chờ thanh toán / khách" và "số lần để hết hạn trong 24 giờ" chạy trên mỗi lần đặt vé.
CREATE INDEX idx_bookings_customer_status_hold ON bookings (customer_id, status, hold_expires_at);
