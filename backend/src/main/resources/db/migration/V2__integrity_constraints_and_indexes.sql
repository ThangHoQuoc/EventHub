-- V2: ràng buộc toàn vẹn và index còn thiếu ở baseline.
-- Ràng buộc CHECK là lớp bảo vệ cuối: kể cả khi code có lỗi, DB vẫn từ chối bán vượt.
-- Nếu DB cũ có dữ liệu vi phạm, migration sẽ dừng ở đây: sửa dữ liệu rồi chạy lại.

-- Kho vé: không âm, không bán vượt.
ALTER TABLE ticket_types
    ADD CONSTRAINT ck_ticket_types_quantity_non_negative CHECK (quantity >= 0),
    ADD CONSTRAINT ck_ticket_types_sold_non_negative CHECK (sold_quantity >= 0),
    ADD CONSTRAINT ck_ticket_types_sold_not_over_quantity CHECK (sold_quantity <= quantity),
    ADD CONSTRAINT ck_ticket_types_price_non_negative CHECK (price >= 0);

-- Số lượng và tiền trên đơn hàng.
ALTER TABLE booking_items
    ADD CONSTRAINT ck_booking_items_quantity_positive CHECK (quantity > 0),
    ADD CONSTRAINT ck_booking_items_amounts_non_negative CHECK (unit_price >= 0 AND subtotal >= 0);

ALTER TABLE bookings
    ADD CONSTRAINT ck_bookings_total_non_negative CHECK (total_amount >= 0);

ALTER TABLE payments
    ADD CONSTRAINT ck_payments_amount_non_negative CHECK (amount >= 0);

ALTER TABLE waitlist_entries
    ADD CONSTRAINT ck_waitlist_entries_quantity_positive CHECK (quantity > 0);

ALTER TABLE waitlist_offers
    ADD CONSTRAINT ck_waitlist_offers_quantity_positive CHECK (quantity > 0);

-- Sự kiện phải kết thúc sau khi bắt đầu.
ALTER TABLE events
    ADD CONSTRAINT ck_events_end_after_start CHECK (end_at > start_at);

-- Mã QR dùng để check-in nên phải duy nhất như ticket_code.
ALTER TABLE issued_tickets
    ADD CONSTRAINT uk_issued_tickets_qr_payload UNIQUE (qr_payload);

-- Index cho các truy vấn nóng (scheduler, danh sách theo người dùng, theo sự kiện).
CREATE INDEX idx_bookings_status_created_at ON bookings (status, created_at);
CREATE INDEX idx_bookings_customer_id ON bookings (customer_id);
CREATE INDEX idx_booking_items_booking_id ON booking_items (booking_id);
CREATE INDEX idx_booking_items_ticket_type_id ON booking_items (ticket_type_id);
CREATE INDEX idx_payments_booking_id ON payments (booking_id);
CREATE INDEX idx_issued_tickets_booking_id ON issued_tickets (booking_id);
CREATE INDEX idx_issued_tickets_customer_id ON issued_tickets (customer_id);
CREATE INDEX idx_ticket_types_event_id ON ticket_types (event_id);
CREATE INDEX idx_events_status_start_at ON events (status, start_at);
CREATE INDEX idx_events_organizer_id ON events (organizer_id);
CREATE INDEX idx_waitlist_entries_type_status_created ON waitlist_entries (ticket_type_id, status, created_at);
CREATE INDEX idx_waitlist_entries_customer_id ON waitlist_entries (customer_id);
CREATE INDEX idx_waitlist_offers_status_expires_at ON waitlist_offers (status, expires_at);
CREATE INDEX idx_waitlist_offers_entry_id ON waitlist_offers (waitlist_entry_id);
