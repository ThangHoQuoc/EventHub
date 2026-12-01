# 📊 EventHub Project Tracking Board & Task Management

> **Dự án**: EventHub — Nền tảng Quản lý sự kiện, Đặt vé trực tuyến, Thanh toán tự động & Check-in QR  
> **Cập nhật lần cuối**: 01/12/2026  
> **Trạng thái tổng thể**: Phase 1–7 đã xong về code (Redis/Redisson, Flyway, CI, Swagger bổ sung ngày 01/12/2026). CI cần chạy xanh trên GitHub trước khi coi là nghiệm thu. Chưa sẵn sàng chạy production: còn thiếu hoàn tiền, đối soát thanh toán, xử lý thanh toán trễ (Giai đoạn 2 của kế hoạch nâng cấp).

---

## 🗺️ Lộ trình Phát triển Tổng quan (Project Timeline)

```mermaid
flowchart TD
    subgraph Hoàn Thành
        P1["Phase 1: Concurrency Invariants & Schedulers (P0)"] --> P2["Phase 2: Core APIs & Frontend Integration (P1)"]
        P2 --> P3["Phase 3: Online Payment VNPay Sandbox (P0)"]
    end
    subgraph Đang Chuẩn Bị Triển Khai
        P3 --> P4["Phase 4: Notification & QR Email Service (P1)"]
    end
    subgraph Giai Đoạn Tiếp Theo
        P4 --> P5["Phase 5: Admin Platform & Revenue Analytics (P2)"]
        P5 --> P6["Phase 6: AI EventMatch Smart Assistant (P2)"]
        P6 --> P7["Phase 7: Redis Caching, Dockerize & CI/CD (P2)"]
    end

    classDef done fill:#d4edda,stroke:#28a745,stroke-width:2px,color:#155724;
    classDef current fill:#cce5ff,stroke:#007bff,stroke-width:3px,color:#004085;
    classDef next fill:#fff3cd,stroke:#ffc107,stroke-width:1px,color:#856404;
    
    class P1,P2,P3 done;
    class P4 current;
    class P5,P6,P7 next;
```

---

## 📋 Chi tiết các Phase & Danh mục Task

### ✅ Phase 1: Invariants Tồn kho, Concurrency & Schedulers (Ưu tiên: P0 — ĐÃ XONG)
*Mục tiêu: Đảm bảo tính toàn vẹn dữ liệu, chống overselling, không double-counting vé, tự động giải phóng vé quá hạn.*

| Mã Task | Tên Task | Phân hệ | Mức ưu tiên | Trạng thái | Tiêu chí nghiệm thu (DoD) |
|---|---|---|---|:---:|---|
| **TSK-101** | Atomic Ticket Reservation | Backend | `P0` | `DONE` | Trừ tồn kho bằng câu query nguyên tử cấp DB, chống race condition. |
| **TSK-102** | Khóa sắp xếp chống Deadlock | Backend | `P0` | `DONE` | Đặt chỗ nhiều loại vé sắp xếp theo `ticketTypeId ASC` trước khi lock. |
| **TSK-103** | Idempotent Payment Confirmation | Backend | `P0` | `DONE` | Bỏ tăng `soldQuantity` lần 2 (ADR-003), khóa bi quan `Booking`, retry an toàn. |
| **TSK-104** | Waitlist Event Dispatcher | Backend | `P1` | `DONE` | Phát `TicketAvailabilityChangedEvent` sau khi hủy booking commit thành công. |
| **TSK-105** | Smart Waitlist Reconciler | Backend | `P1` | `DONE` | Tính budget trừ offer `CREATED`, duyệt FIFO, xử lý TTL 15 phút. |
| **TSK-106** | Schedulers tác vụ nền | Backend | `P1` | `DONE` | `BookingScheduler` hủy đơn quá 15 phút; `WaitlistScheduler` quét offer hết hạn. |
| **TSK-107** | Unit & Concurrency Test Suite | Test | `P0` | `DONE` | 169 test backend. 40 test đồng thời + 2 test migration chạy trên PostgreSQL thật (Testcontainers hoặc biến `EVENTHUB_CONCURRENCY_*`), trên schema do Flyway dựng. |

---

### ✅ Phase 2: Hoàn thiện API Cốt lõi & Kết nối Frontend (Ưu tiên: P1 — ĐÃ XONG)
*Mục tiêu: Cung cấp đầy đủ các endpoint còn thiếu để 20 trang Frontend hoạt động mượt mà với dữ liệu thật.*

| Mã Task | Tên Task | Phân hệ | Mức ưu tiên | Trạng thái | Tiêu chí nghiệm thu (DoD) |
|---|---|---|---|:---:|---|
| **TSK-201** | API Cập nhật Profile `PUT /users/me` | Backend | `P1` | `DONE` | Cho phép cập nhật `fullName`, `phone`, `avatarUrl` của user đang đăng nhập. |
| **TSK-202** | API Đổi mật khẩu `POST /users/change-password` | Backend | `P1` | `DONE` | Kiểm tra mật khẩu cũ qua BCrypt, mã hóa mật khẩu mới (tối thiểu 6 ký tự). |
| **TSK-203** | API Sự kiện Organizer `GET /events/my-events` | Backend | `P1` | `DONE` | Trả về cả sự kiện `DRAFT`, `PUBLISHED`, `CANCELLED` của Organizer có phân trang. |
| **TSK-204** | API Đơn chờ duyệt `GET /bookings/pending` | Backend | `P1` | `DONE` | Dành riêng cho `ADMIN` xem danh sách đơn `PENDING_PAYMENT` chờ đối soát. |
| **TSK-205** | Đấu nối Trang `ProfilePage.tsx` | Frontend | `P1` | `DONE` | Kết nối lưu thông tin, refresh profile và form đổi mật khẩu có thông báo. |
| **TSK-206** | Đấu nối Trang `OrganizerDashboardPage.tsx` | Frontend | `P1` | `DONE` | Sử dụng `getMyEventsApi` hiển thị đầy đủ sự kiện bản nháp của Organizer. |
| **TSK-207** | Nâng cấp Trang `AdminPaymentPage.tsx` | Frontend | `P1` | `DONE` | Hiển thị bảng đơn chờ đối soát với nút "Chọn duyệt" tự động điền mã đơn. |
| **TSK-208** | Frontend Build & Regression Tests | Fullstack | `P0` | `DONE` | 18/18 frontend tests pass; `npm run build` thành công 0 lỗi. |

---

### ✅ Phase 3: Tích hợp Cổng thanh toán trực tuyến tự động (Ưu tiên: P0 — ĐÃ XONG)
*Mục tiêu: Khách hàng thanh toán online qua VNPay Sandbox / MoMo QR và tự động nhận vé trong 5 giây.*

| Mã Task | Tên Task | Phân hệ | Mức ưu tiên | Trạng thái | Tiêu chí nghiệm thu (DoD) |
|---|---|---|---|:---:|---|
| **TSK-301** | Cấu hình & Utility VNPay HMAC-SHA512 | Backend | `P0` | `DONE` | Tạo class `VNPayConfig`, sinh chữ ký số SHA512 bảo mật và đọc cấu hình sandbox. |
| **TSK-302** | API Sinh URL Thanh toán `POST /payments/create-url` | Backend | `P0` | `DONE` | Nhận `bookingId`, kiểm tra quyền sở hữu, sinh redirect URL VNPay chuẩn SHA512. |
| **TSK-303** | API Webhook IPN `GET /payments/vnpay-ipn` | Backend | `P0` | `DONE` | Tiếp nhận thông báo ngầm từ VNPay server, kiểm tra checksum, xác nhận đơn. |
| **TSK-304** | API Callback Trả về `GET /payments/vnpay-callback` | Backend | `P0` | `DONE` | Tiếp nhận redirect của khách hàng, cập nhật booking `CONFIRMED` và xuất vé. |
| **TSK-305** | Đấu nối Giao diện `PaymentPage.tsx` | Frontend | `P1` | `DONE` | Cho phép chọn cổng VNPay Sandbox, bấm thanh toán chuyển hướng sang gateway. |
| **TSK-306** | Đấu nối Giao diện `PaymentResultPage.tsx` | Frontend | `P1` | `DONE` | Đọc params `vnp_ResponseCode`, gọi backend xác thực và hiển thị trạng thái vé. |
| **TSK-307** | Unit Tests & Mock Gateway | Backend | `P1` | `DONE` | 6 unit tests cho luồng VNPay pass 100% (sinh URL, verify checksum, IPN). |

---

### ✅ Phase 4: Dịch vụ Email & Thông báo tự động (Ưu tiên: P1 — ĐÃ XONG)
*Mục tiêu: Gửi email vé điện tử kèm mã QR sau thanh toán và email mời nhận vé từ Waitlist.*

| Mã Task | GitHub Issue | Tên Task | Phân hệ | Mức ưu tiên | Trạng thái | Tiêu chí nghiệm thu (DoD) |
|---|---|---|---|:---:|:---:|---|
| **TSK-401** | [#26](https://github.com/ThangHoQuoc/EventHub/issues/26) | Cấu hình Spring Boot Mail & ZXing QR Code Engine | Backend | `P1` | `DONE` | Bổ sung `spring-boot-starter-mail`, `zxing`, cấu hình SMTP Sandbox và service sinh ảnh QR Code từ `ticketCode`. |
| **TSK-402** | [#27](https://github.com/ThangHoQuoc/EventHub/issues/27) | Thiết kế HTML E-Ticket Template & Async Mail Service | Backend | `P1` | `DONE` | Async mail sender bằng `@Async` ThreadPoolTaskExecutor; HTML email template responsive chèn QR code. |
| **TSK-403** | [#28](https://github.com/ThangHoQuoc/EventHub/issues/28) | Tích hợp Trigger gửi E-Ticket tự động khi thanh toán thành công | Backend | `P1` | `DONE` | Tự động bắn email vé kèm mã QR khi đơn hàng `CONFIRMED` (cả VNPay online lẫn Admin duyệt chuyển khoản). |
| **TSK-404** | [#29](https://github.com/ThangHoQuoc/EventHub/issues/29) | Gửi email thông báo Waitlist Offer & Nhắc nhở hạn chót | Backend | `P1` | `DONE` | Tự động gửi email thông báo khi có vé trống và được phát hành suất WaitlistOffer, đính kèm link thanh toán. |
| **TSK-405** | [#30](https://github.com/ThangHoQuoc/EventHub/issues/30) | API Gửi lại vé điện tử qua Email (Resend E-Ticket) | Backend | `P1` | `DONE` | Endpoint `POST /api/v1/tickets/{ticketCode}/resend-email` cho phép gửi lại vé điện tử vào hòm thư. |
| **TSK-406** | [#31](https://github.com/ThangHoQuoc/EventHub/issues/31) | Frontend: Nút "Gửi lại vé qua Email" & Banner thông báo | Frontend | `P1` | `DONE` | Bổ sung UI trên `PaymentResultPage`, `TicketDetailPage`, `MyBookingsPage` với Toast notification. |
| **TSK-407** | [#32](https://github.com/ThangHoQuoc/EventHub/issues/32) | Unit Tests & Verification cho Notification & QR Engine | Testing | `P1` | `DONE` | Viết unit tests cho QRCodeGenerator, EmailService, trigger thanh toán; 100% test pass. |

---

### ✅ Phase 5: Quản trị Admin Nâng cao & Thống kê Doanh thu (Ưu tiên: P2 — ĐÃ XONG)
*Mục tiêu: Cung cấp dashboard quản trị người dùng toàn sàn và biểu đồ doanh thu theo thời gian thực.*

| Mã Task | GitHub Issue | Tên Task | Phân hệ | Mức ưu tiên | Trạng thái | Tiêu chí nghiệm thu (DoD) |
|---|---|---|---|:---:|:---:|---|
| **TSK-501** | [#33](https://github.com/ThangHoQuoc/EventHub/issues/33) | API Quản lý Người dùng cho Admin (`GET /api/v1/admin/users` & PATCH status) | Backend | `P1` | `DONE` | Tìm kiếm đa điều kiện (tên, email, role, status), phân trang và đổi trạng thái `ACTIVE` / `INACTIVE` / `BANNED`. |
| **TSK-502** | [#34](https://github.com/ThangHoQuoc/EventHub/issues/34) | API Thống kê Doanh thu Toàn sàn cho Admin (`GET /api/v1/admin/stats`) | Backend | `P1` | `DONE` | Tổng doanh thu sàn, tổng vé đã bán, tổng sự kiện active, tổng user và danh sách top sự kiện doanh thu cao nhất. |
| **TSK-503** | [#35](https://github.com/ThangHoQuoc/EventHub/issues/35) | API Thống kê Doanh thu & Tỷ lệ Lấp đầy cho Organizer (`GET /api/v1/events/{id}/stats`) | Backend | `P1` | `DONE` | Doanh thu sự kiện, số lượng bán và tỷ lệ lấp đầy (occupancy rate) từng loại vé, số vé đã check-in. |
| **TSK-504** | [#36](https://github.com/ThangHoQuoc/EventHub/issues/36) | Frontend: Trang Quản lý Người dùng Toàn sàn (`AdminUsersPage.tsx`) | Frontend | `P1` | `DONE` | Giao diện quản lý user phân trang, tìm kiếm thời gian thực, bộ lọc role/status và modal khóa/mở khóa tài khoản. |
| **TSK-505** | [#37](https://github.com/ThangHoQuoc/EventHub/issues/37) | Frontend: Dashboard Thống kê Doanh thu & KPI Admin (`AdminStatsPage.tsx`) | Frontend | `P1` | `DONE` | Bảng số liệu KPI trực quan, bảng xếp hạng các sự kiện có doanh thu lớn nhất trên sàn. |
| **TSK-506** | [#38](https://github.com/ThangHoQuoc/EventHub/issues/38) | Frontend: Thống kê Doanh thu & Tỷ lệ Lấp đầy trên Organizer Dashboard | Frontend | `P1` | `DONE` | Thanh tiến độ bán vé, tỷ lệ lấp đầy, số vé check-in thời gian thực trên giao diện Organizer. |
| **TSK-507** | [#39](https://github.com/ThangHoQuoc/EventHub/issues/39) | Unit Tests & Integration Tests cho Admin & Stats Module | Testing | `P1` | `DONE` | Unit tests đầy đủ cho `AdminUserService`, `AdminStatsService`, `EventStatsService`, kiểm tra quyền 100% pass. |

---

### ✅ Phase 6: Trợ lý AI EventMatch Backend (Ưu tiên: P2 — ĐÃ XONG)
*Mục tiêu: Biến tính năng tìm kiếm sự kiện tự nhiên bằng AI thành sản phẩm thực tế.*

| Mã Task | GitHub Issue | Tên Task | Phân hệ | Mức ưu tiên | Trạng thái | Tiêu chí nghiệm thu (DoD) |
|---|:---:|---|---|:---:|:---:|---|
| **TSK-601** | [#40](https://github.com/ThangHoQuoc/EventHub/issues/40) | Structured Prompt & LLM Client Service | Backend | `P2` | `DONE` | Cấu hình Gemini API / OpenAI API trích xuất yêu cầu (thời gian, địa điểm, ngân sách, chủ đề). |
| **TSK-602** | [#41](https://github.com/ThangHoQuoc/EventHub/issues/41) | API Match Sự kiện `POST /events/match` | Backend | `P2` | `DONE` | Nhận text tự nhiên, lọc database và chấm điểm độ tương thích (0-100%) kèm lý do gợi ý. |
| **TSK-603** | [#42](https://github.com/ThangHoQuoc/EventHub/issues/42) | Đấu nối Trang `EventMatchPage.tsx` | Frontend | `P2` | `DONE` | Khách hàng nhập văn bản tự nhiên, hiển thị kết quả gợi ý thực từ backend kèm điểm match. |

---

### ✅ Phase 7: Tối ưu Caching, Đóng gói Docker & CI/CD (Ưu tiên: P2 — XONG, CHỜ CI XANH)
*Mục tiêu: Đưa hệ thống vào trạng thái Production-Ready và vận hành tự động.*

| Mã Task | GitHub Issue | Tên Task | Phân hệ | Mức ưu tiên | Trạng thái | Tiêu chí nghiệm thu (DoD) |
|---|:---:|---|---|:---:|:---:|---|
| **TSK-701** | [#43](https://github.com/ThangHoQuoc/EventHub/issues/43) | Tích hợp Redis Caching cho Events | Backend | `P2` | `DONE` | `@Cacheable` chi tiết sự kiện public trên Redis (TTL 10 phút, JSON), xóa khi sửa/publish/hủy/hoàn tất. Test: `RedisIntegrationTest`, `EventCacheIntegrationTest`. |
| **TSK-702** | [#44](https://github.com/ThangHoQuoc/EventHub/issues/44) | Redisson Distributed Lock cho Reservation | Backend | `P2` | `DONE` | `RedissonDistributedLockService` khóa 3 scheduler để mỗi lượt chỉ 1 instance chạy (test với 2 RedissonClient). Chống bán vượt vẫn dựa vào khóa hàng PostgreSQL + CHECK `sold_quantity <= quantity` (Flyway V2). |
| **TSK-703** | [#45](https://github.com/ThangHoQuoc/EventHub/issues/45) | Multi-stage Dockerfile cho Backend & Frontend | DevOps | `P2` | `DONE` | Đóng gói Backend (Java 21 JRE slim) và Frontend (Nginx alpine SPA routing). |
| **TSK-704** | [#46](https://github.com/ThangHoQuoc/EventHub/issues/46) | `docker-compose.prod.yml` hoàn chỉnh | DevOps | `P2` | `DONE` | Chạy Postgres 17 + Redis 7 + Backend + Frontend Nginx. Backend bật `EVENTHUB_REDIS_ENABLED`, secret bắt buộc qua biến môi trường. |
| **TSK-705** | [#47](https://github.com/ThangHoQuoc/EventHub/issues/47) | GitHub Actions CI Pipeline | DevOps | `P2` | `CHỜ CI XANH` | `.github/workflows/ci.yml`: backend `mvnw verify` (Testcontainers, bắt buộc không skip), frontend typecheck/test/build, gitleaks, build Docker image. Đánh dấu DONE khi lần chạy đầu trên GitHub xanh. |

---

## 📈 Tóm tắt Tỷ lệ Hoàn thành Dự án

```
[███████████████████████████████████████░] 40/41 TASK (CI chờ lần chạy xanh đầu tiên)
- Phase 1 (Invariants & Concurrency):   [████████████████████] 100% (7/7 Tasks)
- Phase 2 (Core APIs & FE Connect):     [████████████████████] 100% (8/8 Tasks)
- Phase 3 (Online Payment Gateway):     [████████████████████] 100% (7/7 Tasks)
- Phase 4 (Notification & Email):       [████████████████████] 100% (7/7 Tasks)
- Phase 5 (Admin & Analytics):          [████████████████████] 100% (7/7 Tasks)
- Phase 6 (AI EventMatch):              [████████████████████] 100% (3/3 Tasks)
- Phase 7 (Redis, Docker & CI/CD):      [████████████████░░░░] 4/5 Tasks xong, CI chờ chạy xanh
```
