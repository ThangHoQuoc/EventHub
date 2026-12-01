-- V1: schema gốc của EventHub, lấy bằng pg_dump --schema-only từ schema mà Hibernate
-- (ddl-auto=create) sinh ra ở commit trước khi có Flyway. Giữ nguyên tên ràng buộc
-- Hibernate đã sinh để DB cũ (tạo bằng ddl-auto=update) khớp với baseline.
--
-- DB đã có bảng từ trước: Flyway baseline ở version 1 (spring.flyway.baseline-on-migrate)
-- nên file này được bỏ qua, chỉ chạy từ V2 trở đi.
-- Từ đây mọi thay đổi schema là một file V{n}__mo_ta.sql mới. Không sửa file đã chạy.


CREATE TABLE booking_items (
    quantity integer NOT NULL,
    subtotal numeric(38,2) NOT NULL,
    unit_price numeric(38,2) NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    booking_id character varying(255) NOT NULL,
    id character varying(255) NOT NULL,
    ticket_type_id character varying(255) NOT NULL
);

CREATE TABLE bookings (
    total_amount numeric(38,2) NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    customer_id character varying(255) NOT NULL,
    id character varying(255) NOT NULL,
    status character varying(255) NOT NULL,
    CONSTRAINT bookings_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING_PAYMENT'::character varying, 'CONFIRMED'::character varying, 'CANCELLED'::character varying, 'EXPIRED'::character varying])::text[])))
);

CREATE TABLE events (
    created_at timestamp(6) with time zone NOT NULL,
    end_at timestamp(6) with time zone NOT NULL,
    start_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    category character varying(255),
    description text,
    id character varying(255) NOT NULL,
    location character varying(255) NOT NULL,
    organizer_id character varying(255) NOT NULL,
    status character varying(255) NOT NULL,
    thumbnail_url character varying(255),
    title character varying(255) NOT NULL,
    CONSTRAINT events_status_check CHECK (((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'PUBLISHED'::character varying, 'CANCELLED'::character varying, 'COMPLETED'::character varying])::text[])))
);

CREATE TABLE issued_tickets (
    checked_in_at timestamp(6) with time zone,
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    booking_id character varying(255) NOT NULL,
    customer_id character varying(255) NOT NULL,
    id character varying(255) NOT NULL,
    qr_payload character varying(255) NOT NULL,
    status character varying(255) NOT NULL,
    ticket_code character varying(255) NOT NULL,
    ticket_type_id character varying(255) NOT NULL,
    CONSTRAINT issued_tickets_status_check CHECK (((status)::text = ANY ((ARRAY['VALID'::character varying, 'USED'::character varying, 'CANCELLED'::character varying])::text[])))
);

CREATE TABLE payments (
    amount numeric(38,2) NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    paid_at timestamp(6) with time zone,
    updated_at timestamp(6) with time zone NOT NULL,
    booking_id character varying(255) NOT NULL,
    id character varying(255) NOT NULL,
    provider character varying(255) NOT NULL,
    provider_transaction_id character varying(255) NOT NULL,
    status character varying(255) NOT NULL,
    CONSTRAINT payments_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'SUCCESS'::character varying, 'FAILED'::character varying, 'CANCELLED'::character varying])::text[])))
);

CREATE TABLE ticket_types (
    price numeric(38,2),
    quantity integer,
    sold_quantity integer,
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    description character varying(255),
    event_id character varying(255),
    id character varying(255) NOT NULL,
    name character varying(255)
);

CREATE TABLE users (
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    avatar_url character varying(255),
    email character varying(255) NOT NULL,
    full_name character varying(255) NOT NULL,
    id character varying(255) NOT NULL,
    password character varying(255) NOT NULL,
    phone character varying(255),
    role character varying(255) NOT NULL,
    status character varying(255) NOT NULL,
    CONSTRAINT users_role_check CHECK (((role)::text = ANY ((ARRAY['CUSTOMER'::character varying, 'ORGANIZER'::character varying, 'ADMIN'::character varying])::text[]))),
    CONSTRAINT users_status_check CHECK (((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'INACTIVE'::character varying, 'BANNED'::character varying])::text[])))
);

CREATE TABLE waitlist_entries (
    quantity integer NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    customer_id character varying(255) NOT NULL,
    id character varying(255) NOT NULL,
    status character varying(255) NOT NULL,
    ticket_type_id character varying(255) NOT NULL,
    CONSTRAINT waitlist_entries_status_check CHECK (((status)::text = ANY ((ARRAY['WAITING'::character varying, 'OFFERED'::character varying, 'CONVERTED'::character varying, 'SKIPPED'::character varying, 'EXPIRED'::character varying, 'CANCELLED'::character varying])::text[])))
);

CREATE TABLE waitlist_offers (
    quantity integer NOT NULL,
    accepted_at timestamp(6) with time zone,
    created_at timestamp(6) with time zone NOT NULL,
    expires_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL,
    converted_booking_id character varying(255),
    id character varying(255) NOT NULL,
    status character varying(255) NOT NULL,
    ticket_type_id character varying(255) NOT NULL,
    waitlist_entry_id character varying(255) NOT NULL,
    CONSTRAINT waitlist_offers_status_check CHECK (((status)::text = ANY ((ARRAY['CREATED'::character varying, 'ACCEPTED'::character varying, 'SKIPPED'::character varying, 'EXPIRED'::character varying, 'CONVERTED_TO_BOOKING'::character varying])::text[])))
);

ALTER TABLE ONLY booking_items
    ADD CONSTRAINT booking_items_pkey PRIMARY KEY (id);

ALTER TABLE ONLY bookings
    ADD CONSTRAINT bookings_pkey PRIMARY KEY (id);

ALTER TABLE ONLY events
    ADD CONSTRAINT events_pkey PRIMARY KEY (id);

ALTER TABLE ONLY issued_tickets
    ADD CONSTRAINT issued_tickets_pkey PRIMARY KEY (id);

ALTER TABLE ONLY issued_tickets
    ADD CONSTRAINT issued_tickets_ticket_code_key UNIQUE (ticket_code);

ALTER TABLE ONLY payments
    ADD CONSTRAINT payments_pkey PRIMARY KEY (id);

ALTER TABLE ONLY ticket_types
    ADD CONSTRAINT ticket_types_pkey PRIMARY KEY (id);

ALTER TABLE ONLY payments
    ADD CONSTRAINT uk_payments_provider_transaction UNIQUE (provider, provider_transaction_id);

ALTER TABLE ONLY users
    ADD CONSTRAINT users_email_key UNIQUE (email);

ALTER TABLE ONLY users
    ADD CONSTRAINT users_pkey PRIMARY KEY (id);

ALTER TABLE ONLY waitlist_entries
    ADD CONSTRAINT waitlist_entries_pkey PRIMARY KEY (id);

ALTER TABLE ONLY waitlist_offers
    ADD CONSTRAINT waitlist_offers_pkey PRIMARY KEY (id);

ALTER TABLE ONLY issued_tickets
    ADD CONSTRAINT fk8rt52hsyp20n3lsu7mhfxkohc FOREIGN KEY (ticket_type_id) REFERENCES ticket_types(id);

ALTER TABLE ONLY waitlist_entries
    ADD CONSTRAINT fk9serk2t58k6hbx17dl0fjco4b FOREIGN KEY (customer_id) REFERENCES users(id);

ALTER TABLE ONLY payments
    ADD CONSTRAINT fkc52o2b1jkxttngufqp3t7jr3h FOREIGN KEY (booking_id) REFERENCES bookings(id);

ALTER TABLE ONLY issued_tickets
    ADD CONSTRAINT fkccvvsbh02bww3uk5ugopyydxl FOREIGN KEY (booking_id) REFERENCES bookings(id);

ALTER TABLE ONLY waitlist_entries
    ADD CONSTRAINT fkd6b52jmy4ryd0rnsuwsrog4p8 FOREIGN KEY (ticket_type_id) REFERENCES ticket_types(id);

ALTER TABLE ONLY events
    ADD CONSTRAINT fkdocju8m76a3f8o6ljh2jrn2ra FOREIGN KEY (organizer_id) REFERENCES users(id);

ALTER TABLE ONLY issued_tickets
    ADD CONSTRAINT fkgkd7iqu42krjl2iv5ljv2iuea FOREIGN KEY (customer_id) REFERENCES users(id);

ALTER TABLE ONLY waitlist_offers
    ADD CONSTRAINT fki898rh44xm8cfqhfd0yk403mj FOREIGN KEY (ticket_type_id) REFERENCES ticket_types(id);

ALTER TABLE ONLY bookings
    ADD CONSTRAINT fkib6gjgj2e9binkktxmm175bmm FOREIGN KEY (customer_id) REFERENCES users(id);

ALTER TABLE ONLY ticket_types
    ADD CONSTRAINT fkl83j9knh8jrssp3skaeubrrk FOREIGN KEY (event_id) REFERENCES events(id);

ALTER TABLE ONLY booking_items
    ADD CONSTRAINT fknmjvuj1fx7v37o3wcfeckn1p1 FOREIGN KEY (ticket_type_id) REFERENCES ticket_types(id);

ALTER TABLE ONLY booking_items
    ADD CONSTRAINT fkrw74irmyat5c39cnjkn02u99m FOREIGN KEY (booking_id) REFERENCES bookings(id);

ALTER TABLE ONLY waitlist_offers
    ADD CONSTRAINT fks78quyfgjuutgoxn9fm3916yy FOREIGN KEY (waitlist_entry_id) REFERENCES waitlist_entries(id);

