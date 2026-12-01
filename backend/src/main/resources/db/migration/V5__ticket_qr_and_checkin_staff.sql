-- V5: Giai đoạn 3 của kế hoạch nâng cấp (vé chống giả và check-in tại cổng).
--  * 3.1 issued_tickets: mã vé ngẫu nhiên, dạng rút gọn để gõ tay, qr_version để vô hiệu QR cũ.
--        QR không còn lưu trong DB: ứng dụng ký HMAC từ (ticketId, eventId, qr_version) mỗi khi cần.
--  * 3.2 check_in_logs: mọi lượt quét (kể cả bị từ chối) và mọi lần hoàn tác, có người thực hiện.
--  * 3.3 event_staff: nhân viên soát vé gắn theo từng sự kiện, organizer mời qua email.

ALTER TABLE issued_tickets ADD COLUMN qr_version integer NOT NULL DEFAULT 1;
ALTER TABLE issued_tickets ADD CONSTRAINT ck_issued_tickets_qr_version CHECK (qr_version >= 1);
ALTER TABLE issued_tickets ADD COLUMN short_code character varying(16);
ALTER TABLE issued_tickets ADD COLUMN checked_in_by character varying(255) REFERENCES users (id);

-- Mã cũ dạng "EVH-<bookingId>-<số thứ tự>" đoán được từ mã đơn: cấp lại mã ngẫu nhiên 128 bit
-- (32 ký tự hex lấy từ SHA-256 của 2 UUID ngẫu nhiên). Mã hex vẫn hợp lệ khi gõ tay.
UPDATE issued_tickets
SET ticket_code = upper(left(encode(sha256(convert_to(gen_random_uuid()::text || gen_random_uuid()::text, 'UTF8')), 'hex'), 32));
UPDATE issued_tickets SET short_code = left(ticket_code, 10);
ALTER TABLE issued_tickets ALTER COLUMN short_code SET NOT NULL;
CREATE INDEX idx_issued_tickets_short_code ON issued_tickets (short_code);

-- QR cũ "EVENTHUB|TICKET|<mã>" không có chữ ký: bỏ hẳn. Khách xem QR mới trong mục "Vé của tôi".
ALTER TABLE issued_tickets DROP CONSTRAINT IF EXISTS uk_issued_tickets_qr_payload;
ALTER TABLE issued_tickets DROP COLUMN qr_payload;

CREATE TABLE event_staff (
    id                character varying(255) NOT NULL PRIMARY KEY,
    event_id          character varying(255) NOT NULL REFERENCES events (id),
    email             character varying(255) NOT NULL,
    user_id           character varying(255) REFERENCES users (id),
    status            character varying(32)  NOT NULL,
    invite_token_hash character varying(64),
    invite_expires_at timestamp(6) with time zone,
    invited_by        character varying(255) NOT NULL REFERENCES users (id),
    accepted_at       timestamp(6) with time zone,
    revoked_at        timestamp(6) with time zone,
    created_at        timestamp(6) with time zone NOT NULL,
    updated_at        timestamp(6) with time zone NOT NULL,
    -- email luôn lưu chữ thường: mỗi địa chỉ chỉ có một dòng cho mỗi sự kiện.
    CONSTRAINT uk_event_staff_event_email UNIQUE (event_id, email),
    CONSTRAINT uk_event_staff_invite_token UNIQUE (invite_token_hash),
    CONSTRAINT ck_event_staff_status CHECK (status IN ('INVITED', 'ACTIVE', 'REVOKED'))
);
CREATE INDEX idx_event_staff_user_status ON event_staff (user_id, status);

CREATE TABLE check_in_logs (
    id           character varying(255) NOT NULL PRIMARY KEY,
    event_id     character varying(255) NOT NULL REFERENCES events (id),
    ticket_id    character varying(255) REFERENCES issued_tickets (id),
    actor_id     character varying(255) NOT NULL REFERENCES users (id),
    action       character varying(16)  NOT NULL,
    result       character varying(32)  NOT NULL,
    input_method character varying(16)  NOT NULL,
    note         character varying(500),
    created_at   timestamp(6) with time zone NOT NULL,
    updated_at   timestamp(6) with time zone NOT NULL,
    CONSTRAINT ck_check_in_logs_action CHECK (action IN ('SCAN', 'UNDO')),
    CONSTRAINT ck_check_in_logs_input_method CHECK (input_method IN ('QR', 'CODE', 'MANUAL')),
    CONSTRAINT ck_check_in_logs_result CHECK (result IN
        ('OK', 'ALREADY_USED', 'WRONG_EVENT', 'CANCELLED', 'NOT_FOUND', 'INVALID_QR', 'TOO_EARLY', 'EVENT_CLOSED', 'UNDONE'))
);
CREATE INDEX idx_check_in_logs_event_created ON check_in_logs (event_id, created_at);
CREATE INDEX idx_check_in_logs_ticket ON check_in_logs (ticket_id);
