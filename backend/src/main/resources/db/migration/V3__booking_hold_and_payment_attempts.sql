-- V3: Giai đoạn 2.1–2.4 của kế hoạch nâng cấp.
--  * bookings.hold_expires_at: MỘT mốc hết hạn duy nhất cho giữ chỗ, dùng chung cho scheduler hết hạn
--    và vnp_ExpireDate của link VNPay.
--  * payment_attempts: mỗi lần khách bấm "thanh toán" là một attempt với TxnRef riêng.
--  * refunds: tiền đã về nhưng không giao được vé (hết vé, sự kiện hủy, trả trùng) luôn có bản ghi hoàn tiền.

ALTER TABLE bookings ADD COLUMN hold_expires_at timestamp(6) with time zone;
-- Đơn cũ: giữ đúng hành vi trước đây (hết hạn sau 15 phút kể từ lúc tạo).
UPDATE bookings SET hold_expires_at = created_at + INTERVAL '15 minutes' WHERE hold_expires_at IS NULL;
ALTER TABLE bookings ALTER COLUMN hold_expires_at SET NOT NULL;

DROP INDEX IF EXISTS idx_bookings_status_created_at;
CREATE INDEX idx_bookings_status_hold_expires_at ON bookings (status, hold_expires_at);

CREATE TABLE payment_attempts (
    id                      character varying(255) NOT NULL PRIMARY KEY,
    booking_id              character varying(255) NOT NULL REFERENCES bookings (id),
    provider                character varying(32)  NOT NULL,
    txn_ref                 character varying(64)  NOT NULL,
    amount                  numeric(38,2)          NOT NULL,
    status                  character varying(32)  NOT NULL,
    expires_at              timestamp(6) with time zone NOT NULL,
    provider_transaction_id character varying(255),
    provider_response_code  character varying(16),
    raw_response            text,
    completed_at            timestamp(6) with time zone,
    created_at              timestamp(6) with time zone NOT NULL,
    updated_at              timestamp(6) with time zone NOT NULL,
    CONSTRAINT uk_payment_attempts_txn_ref UNIQUE (txn_ref),
    CONSTRAINT ck_payment_attempts_amount_non_negative CHECK (amount >= 0),
    CONSTRAINT ck_payment_attempts_status CHECK (status IN
        ('PENDING', 'SUCCESS', 'SUCCESS_LATE', 'REFUND_REQUIRED', 'FAILED', 'EXPIRED'))
);
CREATE INDEX idx_payment_attempts_booking_id ON payment_attempts (booking_id);
CREATE INDEX idx_payment_attempts_status_expires_at ON payment_attempts (status, expires_at);

CREATE TABLE refunds (
    id                 character varying(255) NOT NULL PRIMARY KEY,
    booking_id         character varying(255) NOT NULL REFERENCES bookings (id),
    payment_attempt_id character varying(255) NOT NULL REFERENCES payment_attempts (id),
    amount             numeric(38,2)          NOT NULL,
    reason             character varying(32)  NOT NULL,
    status             character varying(32)  NOT NULL,
    note               text,
    created_at         timestamp(6) with time zone NOT NULL,
    updated_at         timestamp(6) with time zone NOT NULL,
    -- Một attempt chỉ sinh tối đa một yêu cầu hoàn tiền, kể cả khi IPN bị gửi lặp.
    CONSTRAINT uk_refunds_payment_attempt UNIQUE (payment_attempt_id),
    CONSTRAINT ck_refunds_amount_positive CHECK (amount > 0),
    CONSTRAINT ck_refunds_reason CHECK (reason IN ('NO_INVENTORY', 'EVENT_UNAVAILABLE', 'DUPLICATE_PAYMENT')),
    CONSTRAINT ck_refunds_status CHECK (status IN ('REQUESTED', 'APPROVED', 'PROCESSING', 'SUCCEEDED', 'FAILED'))
);
CREATE INDEX idx_refunds_booking_id ON refunds (booking_id);
CREATE INDEX idx_refunds_status ON refunds (status);
