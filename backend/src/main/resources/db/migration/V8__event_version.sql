-- Khóa lạc quan cho sự kiện: chặn lượt sửa dựa trên bản cũ ghi đè trạng thái mới (ví dụ CANCELLED thành PUBLISHED).
ALTER TABLE events
    ADD COLUMN version bigint NOT NULL DEFAULT 0;
