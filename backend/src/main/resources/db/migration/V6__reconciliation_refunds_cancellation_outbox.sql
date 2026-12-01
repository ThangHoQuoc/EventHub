-- V6: phần còn lại của Giai đoạn 2.
--  * 2.5 đối soát: payment_attempts ghi lần kiểm tra querydr gần nhất; audit_logs cho mọi thao tác tay của admin.
--  * 2.6 hoàn tiền: state machine đầy đủ (thêm REJECTED), thử lại có hạn, chính sách hoàn chọn theo sự kiện
--        và chụp lại vào booking lúc đặt; booking REFUNDED khi khách hoàn vé.
--  * 2.7 hủy sự kiện: yêu cầu hủy (organizer gửi, admin duyệt) và outbox email.

-- 2.5 ---------------------------------------------------------------------------------------------
ALTER TABLE payment_attempts ADD COLUMN last_checked_at timestamp(6) with time zone;
ALTER TABLE payment_attempts ADD COLUMN check_count integer NOT NULL DEFAULT 0;
-- Kết quả đối soát lệch (sai số tiền, cổng báo trạng thái lạ): hiện trên màn admin.
ALTER TABLE payment_attempts ADD COLUMN reconcile_note text;
CREATE INDEX idx_payment_attempts_status_created ON payment_attempts (status, created_at);

CREATE TABLE audit_logs (
    id          character varying(255) NOT NULL PRIMARY KEY,
    actor_id    character varying(255) REFERENCES users (id),
    action      character varying(64)  NOT NULL,
    target_type character varying(32)  NOT NULL,
    target_id   character varying(255) NOT NULL,
    details     text,
    created_at  timestamp(6) with time zone NOT NULL,
    updated_at  timestamp(6) with time zone NOT NULL
);
CREATE INDEX idx_audit_logs_target ON audit_logs (target_type, target_id);
CREATE INDEX idx_audit_logs_created ON audit_logs (created_at);

-- 2.6 ---------------------------------------------------------------------------------------------
ALTER TABLE events ADD COLUMN refund_policy character varying(32) NOT NULL DEFAULT 'NO_REFUND';
ALTER TABLE events ADD CONSTRAINT ck_events_refund_policy CHECK (refund_policy IN ('NO_REFUND', 'FLEXIBLE', 'STANDARD'));
ALTER TABLE bookings ADD COLUMN refund_policy character varying(32) NOT NULL DEFAULT 'NO_REFUND';
ALTER TABLE bookings ADD CONSTRAINT ck_bookings_refund_policy CHECK (refund_policy IN ('NO_REFUND', 'FLEXIBLE', 'STANDARD'));

ALTER TABLE bookings DROP CONSTRAINT bookings_status_check;
ALTER TABLE bookings ADD CONSTRAINT bookings_status_check CHECK (status IN
    ('PENDING_PAYMENT', 'CONFIRMED', 'CANCELLED', 'EXPIRED', 'REFUNDED'));

-- Đơn chuyển khoản xác nhận tay trước đây không có attempt: hoàn tiền của chúng xử lý tay.
ALTER TABLE refunds ALTER COLUMN payment_attempt_id DROP NOT NULL;
ALTER TABLE refunds ADD COLUMN provider_ref character varying(255);
ALTER TABLE refunds ADD COLUMN attempts integer NOT NULL DEFAULT 0;
ALTER TABLE refunds ADD COLUMN last_error text;
ALTER TABLE refunds ADD COLUMN next_attempt_at timestamp(6) with time zone;
ALTER TABLE refunds ADD COLUMN requested_by character varying(255) REFERENCES users (id);
ALTER TABLE refunds ADD COLUMN decided_by character varying(255) REFERENCES users (id);
ALTER TABLE refunds ADD COLUMN decided_at timestamp(6) with time zone;
ALTER TABLE refunds ADD COLUMN completed_at timestamp(6) with time zone;

ALTER TABLE refunds DROP CONSTRAINT ck_refunds_reason;
ALTER TABLE refunds ADD CONSTRAINT ck_refunds_reason CHECK (reason IN
    ('NO_INVENTORY', 'EVENT_UNAVAILABLE', 'DUPLICATE_PAYMENT', 'CUSTOMER_REQUEST', 'EVENT_CANCELLED'));
ALTER TABLE refunds DROP CONSTRAINT ck_refunds_status;
ALTER TABLE refunds ADD CONSTRAINT ck_refunds_status CHECK (status IN
    ('REQUESTED', 'APPROVED', 'REJECTED', 'PROCESSING', 'SUCCEEDED', 'FAILED'));

-- Một attempt chỉ có một yêu cầu hoàn tiền còn hiệu lực (yêu cầu bị từ chối không tính).
ALTER TABLE refunds DROP CONSTRAINT uk_refunds_payment_attempt;
CREATE UNIQUE INDEX uk_refunds_active_payment_attempt ON refunds (payment_attempt_id) WHERE status <> 'REJECTED';
-- Hủy sự kiện chạy lại không tạo hoàn tiền trùng cho cùng một đơn.
CREATE UNIQUE INDEX uk_refunds_event_cancelled_booking ON refunds (booking_id) WHERE reason = 'EVENT_CANCELLED';
CREATE INDEX idx_refunds_status_next_attempt ON refunds (status, next_attempt_at);

-- 2.7 ---------------------------------------------------------------------------------------------
CREATE TABLE event_cancellations (
    id            character varying(255) NOT NULL PRIMARY KEY,
    event_id      character varying(255) NOT NULL REFERENCES events (id),
    requested_by  character varying(255) NOT NULL REFERENCES users (id),
    reason        text                   NOT NULL,
    status        character varying(32)  NOT NULL,
    decided_by    character varying(255) REFERENCES users (id),
    decided_at    timestamp(6) with time zone,
    decision_note text,
    completed_at  timestamp(6) with time zone,
    created_at    timestamp(6) with time zone NOT NULL,
    updated_at    timestamp(6) with time zone NOT NULL,
    CONSTRAINT ck_event_cancellations_status CHECK (status IN ('REQUESTED', 'APPROVED', 'REJECTED', 'COMPLETED'))
);
-- Mỗi sự kiện tối đa một yêu cầu hủy đang mở/đã duyệt.
CREATE UNIQUE INDEX uk_event_cancellations_open ON event_cancellations (event_id) WHERE status <> 'REJECTED';

CREATE TABLE outbox_messages (
    id              character varying(255) NOT NULL PRIMARY KEY,
    kind            character varying(64)  NOT NULL,
    recipient       character varying(255) NOT NULL,
    subject         character varying(500) NOT NULL,
    body            text                   NOT NULL,
    status          character varying(16)  NOT NULL,
    attempts        integer                NOT NULL DEFAULT 0,
    next_attempt_at timestamp(6) with time zone NOT NULL,
    last_error      text,
    sent_at         timestamp(6) with time zone,
    dedupe_key      character varying(255),
    created_at      timestamp(6) with time zone NOT NULL,
    updated_at      timestamp(6) with time zone NOT NULL,
    CONSTRAINT uk_outbox_messages_dedupe_key UNIQUE (dedupe_key),
    CONSTRAINT ck_outbox_messages_status CHECK (status IN ('PENDING', 'SENT', 'FAILED'))
);
CREATE INDEX idx_outbox_messages_status_next ON outbox_messages (status, next_attempt_at);
