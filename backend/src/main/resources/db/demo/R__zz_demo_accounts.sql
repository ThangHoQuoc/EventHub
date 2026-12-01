-- Tài khoản demo cho 3 vai trò + nhân viên soát vé (mục 5.2). Chỉ nạp ở profile demo.
-- Mật khẩu chung lấy từ placeholder demo_password_hash (biến DEMO_PASSWORD_HASH, dạng bcrypt),
-- nên không có mật khẩu demo nào nằm trong repo. Tên có tiền tố "zz" vì Flyway chạy repeatable migration
-- theo thứ tự mô tả: file này phải chạy sau R__seed_demo.sql.

INSERT INTO users (id, email, password, full_name, phone, role, status, created_at, updated_at)
VALUES
  ('usr-demo-admin', 'demo-admin@eventhub.vn', '${demo_password_hash}', 'Quản trị viên Demo', NULL, 'ADMIN', 'ACTIVE', NOW(), NOW()),
  ('usr-demo-staff', 'demo-staff@eventhub.vn', '${demo_password_hash}', 'Nhân viên soát vé Demo', NULL, 'CUSTOMER', 'ACTIVE', NOW(), NOW())
ON CONFLICT (email) DO UPDATE SET password = EXCLUDED.password, role = EXCLUDED.role, status = 'ACTIVE';

-- Tài khoản mẫu có sẵn trong seed dùng mật khẩu demo thay cho mật khẩu mặc định yếu.
UPDATE users SET password = '${demo_password_hash}', status = 'ACTIVE'
WHERE email IN ('organizer@eventhub.vn', 'music.stage@eventhub.vn', 'nguyenvana@gmail.com',
                'tranthib@gmail.com', 'lequangc@gmail.com', 'phamthid@gmail.com');

-- Sự kiện "đang mở cổng" để khách thử trọn luồng mua -> nhận vé -> check-in bất cứ lúc nào trong ngày.
-- Giờ tính theo lúc nạp (mỗi lần reset hằng đêm): cổng check-in mở ngay (mở trước giờ bắt đầu 3 giờ).
INSERT INTO events (id, title, description, category, location, start_at, end_at, status, thumbnail_url, organizer_id, created_at, updated_at)
VALUES (
  'evt-demo-live',
  'EventHub Demo: Mua vé và check-in thử',
  'Sự kiện dành cho người xem demo. Đặt vé miễn phí (hoặc vé VNPay sandbox), mở vé QR trong mục Vé của tôi, rồi đăng nhập tài khoản nhân viên soát vé để quét.',
  'Công nghệ',
  'Trực tuyến',
  NOW() + INTERVAL '1 hour',
  NOW() + INTERVAL '26 hours',
  'PUBLISHED',
  'https://images.unsplash.com/photo-1540575467063-178a50c2df87?auto=format&fit=crop&w=1200&q=80',
  'usr-organizer-01',
  NOW(),
  NOW()
)
ON CONFLICT (id) DO UPDATE SET start_at = EXCLUDED.start_at, end_at = EXCLUDED.end_at, status = 'PUBLISHED';

INSERT INTO ticket_types (id, event_id, name, description, price, quantity, sold_quantity, created_at, updated_at)
VALUES
  ('tt-demo-free', 'evt-demo-live', 'Vé miễn phí', 'Nhận vé ngay, không cần thanh toán', 0.00, 100000, 0, NOW(), NOW()),
  ('tt-demo-vnpay', 'evt-demo-live', 'Vé VNPay sandbox', 'Thanh toán bằng thẻ thử của VNPay sandbox', 10000.00, 100000, 0, NOW(), NOW())
ON CONFLICT (id) DO NOTHING;

-- Nhân viên demo được phân công soát vé các sự kiện của organizer@eventhub.vn dùng trong demo.
INSERT INTO event_staff (id, event_id, email, user_id, status, invited_by, accepted_at, created_at, updated_at)
VALUES
  ('staff-demo-live', 'evt-demo-live', 'demo-staff@eventhub.vn', 'usr-demo-staff', 'ACTIVE', 'usr-organizer-01', NOW(), NOW(), NOW()),
  ('staff-demo-art', 'evt-modern-art-gallery-hcm', 'demo-staff@eventhub.vn', 'usr-demo-staff', 'ACTIVE', 'usr-organizer-01', NOW(), NOW(), NOW()),
  ('staff-demo-ai', 'evt-ai-bootcamp-2026', 'demo-staff@eventhub.vn', 'usr-demo-staff', 'ACTIVE', 'usr-organizer-01', NOW(), NOW(), NOW())
ON CONFLICT (event_id, email) DO UPDATE SET status = 'ACTIVE', user_id = EXCLUDED.user_id, revoked_at = NULL;
