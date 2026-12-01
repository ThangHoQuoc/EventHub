-- Giai đoạn 4 (4.2–4.4): cửa sổ bán, quản lý kho sau khi mở bán, waitlist giữ chỗ thật.

-- 4.2 Cửa sổ bán theo loại vé. NULL = mở ngay khi sự kiện được công khai / đóng lúc sự kiện bắt đầu.
ALTER TABLE ticket_types
    ADD COLUMN sale_start_at timestamp(6) with time zone,
    ADD COLUMN sale_end_at   timestamp(6) with time zone,
    -- 4.3 Tạm dừng bán và ẩn loại vé (vé mời, vé nội bộ: vẫn mua được bằng link trực tiếp).
    ADD COLUMN sales_paused  boolean NOT NULL DEFAULT false,
    ADD COLUMN hidden        boolean NOT NULL DEFAULT false,
    -- 4.4 Số vé đang giữ cho lời mời waitlist (offer CREATED). Không bán công khai phần này.
    ADD COLUMN offered_quantity integer NOT NULL DEFAULT 0;

UPDATE ticket_types t
SET offered_quantity = COALESCE((SELECT SUM(o.quantity) FROM waitlist_offers o
                                 WHERE o.ticket_type_id = t.id AND o.status = 'CREATED'), 0);

ALTER TABLE ticket_types
    ADD CONSTRAINT ck_ticket_types_offered_non_negative CHECK (offered_quantity >= 0),
    ADD CONSTRAINT ck_ticket_types_sale_window CHECK (sale_start_at IS NULL OR sale_end_at IS NULL OR sale_start_at < sale_end_at);
