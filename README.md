![EventHub — hệ thống quản lý sự kiện và đặt vé](docs/assets/eventhub-banner.svg)

# EventHub

**Hệ thống quản lý sự kiện, đặt vé và check-in bằng QR.**

EventHub gồm backend Java/Spring Boot và frontend React/TypeScript, phục vụ ba vai trò: khách hàng, nhà tổ chức và quản trị viên. Dự án tập trung vào tính nhất quán của tồn kho và các chuyển trạng thái trong luồng đặt vé.

[![CI](https://github.com/ThangHoQuoc/EventHub/actions/workflows/ci.yml/badge.svg)](https://github.com/ThangHoQuoc/EventHub/actions/workflows/ci.yml)
![Java 21](https://img.shields.io/badge/Java-21-ED8B00?style=flat-square)
![Spring Boot 3.5](https://img.shields.io/badge/Spring_Boot-3.5-6DB33F?style=flat-square)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-4169E1?style=flat-square)
![React 19](https://img.shields.io/badge/React-19-149ECA?style=flat-square)
![TypeScript](https://img.shields.io/badge/TypeScript-3178C6?style=flat-square)

[Demo giao diện](https://event-hub-sooty-seven.vercel.app) · [Kiến trúc](docs/architecture/architecture-overview.md) · [API](docs/api/endpoint-catalog.md) · [Tài liệu](docs/README.md)

Demo giao diện phụ thuộc backend và cấu hình tích hợp của môi trường triển khai. Cấu hình bản demo đầy đủ (backend + DB + tài khoản 3 vai trò + reset hằng đêm) và luồng thử 3 phút nằm trong [docs/deployment/demo.md](docs/deployment/demo.md).

![Luồng chính: khách đặt vé miễn phí, mở vé QR, nhân viên soát vé check-in, quét lần hai bị báo đã dùng](docs/assets/demo-flow.gif)

*Luồng chính trong 30 giây, quay trên profile `demo` (khách đặt vé, mở vé QR, nhân viên check-in, quét lần hai bị từ chối). Ảnh bìa sự kiện trống vì môi trường quay không tải được ảnh ngoài.*

## Điểm nổi bật, kèm bằng chứng

| Điều hệ thống đảm bảo | Cách làm | Bằng chứng trong repo |
| --- | --- | --- |
| Không bán vượt khi nhiều người tranh vé cuối | Cập nhật có điều kiện + khóa hàng PostgreSQL, thứ tự khóa cố định ([ADR-007](docs/decisions/ADR-007-db-row-locks-over-redis-locks.md)) | Load test k6: **1.000 khách đồng thời tranh 100 vé, đối chiếu DB 0 vé bán vượt, 0 lỗi 5xx** ([kết quả và điều kiện đo](load-test/results/README.md)); test đồng thời trên Postgres thật trong CI |
| Không có khách bị trừ tiền mà không có vé | `PaymentAttempt` idempotent theo `txnRef`, IPN xử lý lặp an toàn, thanh toán trễ được xác nhận lại hoặc tự hoàn tiền, job đối soát `querydr` mỗi 5 phút | `VnpayPaymentFlowTest`, `ReconciliationRefundCancellationFlowTest` |
| Hoàn tiền và hủy sự kiện có kiểm soát | State machine hoàn tiền, chính sách hoàn chụp vào đơn lúc mua, hủy sự kiện đã có đơn trả tiền phải chờ admin duyệt | `RefundRulesTest`, `ReconciliationRefundCancellationFlowTest` |
| Email không mất, không gửi cho giao dịch đã rollback | Transactional outbox ([ADR-008](docs/decisions/ADR-008-transactional-email-outbox.md)) | `OutboxDispatcherTest` |
| Vé không làm giả được | QR ký HMAC có phiên bản, check-in theo sự kiện với nhân viên soát vé riêng ([ADR-009](docs/decisions/ADR-009-hmac-signed-versioned-ticket-qr.md)) | `TicketQrSignerTest`, `CheckInFlowTest` |
| Hàng chờ công bằng | Lời mời giữ chỗ thật, người mua thường nhường cho người đang chờ, khung giờ bán ([ADR-006](docs/decisions/ADR-006-waitlist-runtime-and-offer-transitions.md)) | `WaitlistConcurrencyTest` |
| Truy được một đơn trong log, đếm được đơn và thanh toán | `requestId` cho mọi request và lượt job, `bookingId` trong log luồng đặt vé và thanh toán, log JSON ở prod; metrics Micrometer cho đơn tạo, từ chối, hết hạn và kết quả thanh toán ([chi tiết](docs/development/observability.md)) | `VnpayPaymentFlowTest`, `RequestIdFilterTest` |

## Khám phá dự án trong 5 phút

1. Xem [luồng đặt vé](docs/architecture/major-flows.md) và [thiết kế dữ liệu](docs/data/database-design.md).
2. Đọc [BookingServiceImpl](backend/src/main/java/com/eventhub/eventhub_backend/booking/service/Impl/BookingServiceImpl.java) cùng [query giữ tồn kho](backend/src/main/java/com/eventhub/eventhub_backend/ticket/repository/TicketTypeRepository.java).
3. Xem [kiểm thử đồng thời](backend/src/test/java/com/eventhub/eventhub_backend/concurrency/) để hiểu cách kiểm chứng các chuyển trạng thái.

## Cấu trúc repository

```text
EventHub/
├── backend/                 Spring Boot API và kiểm thử nghiệp vụ
├── frontend/                React, TypeScript và giao diện theo vai trò
├── docs/                    Kiến trúc, API, dữ liệu và quyết định thiết kế
├── load-test/               Kịch bản k6 và hướng dẫn kiểm chứng
├── .github/workflows/       Kiểm thử và build trên CI
└── docker-compose.prod.yml  Cấu hình đóng gói các dịch vụ
```

## Chức năng

| Vai trò | Luồng chính trong source |
| --- | --- |
| Khách hàng | Đăng ký/đăng nhập, khám phá sự kiện, gợi ý bằng câu tự nhiên (EventMatch), đặt vé (có vé miễn phí), thanh toán VNPay, xem vé QR và cấp lại QR, yêu cầu hoàn vé, tham gia/rời hàng chờ và nhận lời mời |
| Nhà tổ chức | Tạo sự kiện, cấu hình loại vé (giờ mở/đóng bán, tạm dừng, ẩn, sửa sau khi xuất bản), chính sách hoàn tiền, xuất bản/hủy sự kiện, mời nhân viên soát vé, check-in, dashboard tách vé đã trả/đang giữ/đã check-in/đã hoàn |
| Nhân viên soát vé | Quét QR hoặc nhập mã vé tại cổng của sự kiện được mời, hoàn tác lượt quét nhầm |
| Quản trị viên | Quản lý tài khoản, duyệt hoàn tiền và hủy sự kiện, báo cáo đối soát thanh toán, xác nhận thanh toán thủ công có lý do và nhật ký, thống kê doanh thu ròng của sàn |

## Quyết định thiết kế

- [ADR-007](docs/decisions/ADR-007-db-row-locks-over-redis-locks.md): khóa hàng PostgreSQL là nguồn sự thật cho tồn kho; Redis chỉ cho khóa scheduler, rate limit và cache.
- [ADR-008](docs/decisions/ADR-008-transactional-email-outbox.md): gửi email qua transactional outbox, at-least-once.
- [ADR-009](docs/decisions/ADR-009-hmac-signed-versioned-ticket-qr.md): QR vé ký HMAC có phiên bản.
- [ADR-010](docs/decisions/ADR-010-gemini-extraction-only.md): AI (Claude, rồi Gemini) chỉ trích xuất sở thích, backend tự xếp hạng, có fallback theo luật.
- [ADR-005](docs/decisions/ADR-005-booking-and-checkin-concurrency.md), [ADR-006](docs/decisions/ADR-006-waitlist-runtime-and-offer-transitions.md): tuần tự hóa chuyển trạng thái booking, check-in và hàng chờ.

Tồn kho của một loại vé: `soldQuantity` gồm vé đã trả tiền và vé đang giữ cho đơn chờ thanh toán; `offeredQuantity` là vé đang giữ cho lời mời hàng chờ. Khách mua thường chỉ thấy `quantity - soldQuantity - offeredQuantity`.

## Công nghệ

| Thành phần | Công nghệ |
| --- | --- |
| Backend | Java 21, Spring Boot 3.5, Spring MVC, Spring Security, Spring Data JPA/Hibernate |
| Database | PostgreSQL, Flyway migration; H2 cho test đơn vị |
| Cache / khóa | Redis + Redisson (bật bằng `EVENTHUB_REDIS_ENABLED=true`) |
| Tài liệu API | springdoc-openapi, Swagger UI tại `/swagger-ui.html` (tắt ở prod) |
| Frontend | React 19, TypeScript, Vite, React Router |
| Tích hợp | VNPay, Spring Mail, QR qua ZXing và thư viện frontend |
| Kiểm thử | JUnit 5, Mockito, Testcontainers (PostgreSQL, Redis), Node test runner; kịch bản tải k6 |
| Đóng gói và CI | Maven Wrapper, Docker Compose, Nginx, GitHub Actions |

## Kiến trúc tổng quan

```mermaid
flowchart LR
    User[Khách / Organizer / Nhân viên / Admin] --> FE[React + TypeScript<br/>Vercel]
    FE -->|REST + JWT| API[Spring MVC + Security]
    API --> Service[Nghiệp vụ trong transaction<br/>khóa hàng, thứ tự khóa cố định]
    Service --> DB[(PostgreSQL<br/>Flyway)]
    Service -->|ghi cùng transaction| Outbox[(outbox_messages)]
    VNPay[VNPay] -->|IPN / return| API
    Service -->|tạo link, ngoài transaction| VNPay
    Service -->|trích xuất sở thích, có timeout| AI[Claude, dự phòng Gemini]
    subgraph Jobs[Job nền, một instance nhờ khóa scheduler]
        J1[Hết hạn giữ chỗ / lời mời]
        J2[Đối soát querydr]
        J3[Hoàn tiền qua VNPay]
        J4[Xử lý hủy sự kiện]
        J5[Gửi email outbox]
    end
    Jobs --> Service
    J2 --> VNPay
    J3 --> VNPay
    J5 --> Mail[SMTP]
    Service -.tùy chọn khi nhiều instance.-> Redis[(Redis<br/>khóa scheduler, rate limit, cache)]
```

Backend tổ chức theo module nghiệp vụ, mỗi module có controller, DTO, service và repository. [Module index](docs/architecture/module-index.md) giúp lần theo source; [các luồng chính](docs/architecture/major-flows.md) giải thích tương tác giữa module.

## Vòng đời trạng thái

**Booking**

```mermaid
stateDiagram-v2
    [*] --> PENDING_PAYMENT: đặt vé có phí (giữ chỗ)
    [*] --> CONFIRMED: vé miễn phí
    PENDING_PAYMENT --> CONFIRMED: thanh toán thành công
    PENDING_PAYMENT --> CANCELLED: khách hủy / sự kiện bị hủy
    PENDING_PAYMENT --> EXPIRED: hết hạn giữ chỗ
    EXPIRED --> CONFIRMED: tiền về trễ, còn vé
    CANCELLED --> CONFIRMED: tiền về trễ, còn vé
    CONFIRMED --> REFUNDED: duyệt hoàn tiền / sự kiện bị hủy
    CONFIRMED --> CANCELLED: hủy sự kiện (vé miễn phí)
```

**PaymentAttempt** (một lần gửi sang cổng)

```mermaid
stateDiagram-v2
    [*] --> PENDING: tạo link VNPay
    PENDING --> SUCCESS: IPN / querydr báo đã trả, đơn còn giữ chỗ
    PENDING --> FAILED: cổng báo thất bại
    PENDING --> EXPIRED: đơn hết hạn giữ chỗ
    EXPIRED --> SUCCESS_LATE: tiền về trễ, giữ lại được chỗ
    EXPIRED --> REFUND_REQUIRED: tiền về trễ, hết vé hoặc hết giờ bán
    REFUND_REQUIRED --> [*]: kèm một Refund tự động
```

**Refund**

```mermaid
stateDiagram-v2
    [*] --> REQUESTED: khách yêu cầu (theo chính sách)
    [*] --> APPROVED: hoàn bắt buộc (hủy sự kiện, tiền về trễ)
    REQUESTED --> APPROVED: admin duyệt
    REQUESTED --> REJECTED: admin từ chối
    APPROVED --> PROCESSING: job gọi API hoàn của VNPay
    APPROVED --> SUCCEEDED: hoàn tay
    PROCESSING --> SUCCEEDED
    PROCESSING --> FAILED: lỗi cổng / quá số lần thử
    FAILED --> APPROVED: admin thử lại
    FAILED --> SUCCEEDED: admin xác nhận đã hoàn tay
```

**Ticket**

```mermaid
stateDiagram-v2
    [*] --> VALID: đơn được xác nhận
    VALID --> USED: quét QR / nhập mã tại cổng
    USED --> VALID: hoàn tác trong thời gian cho phép
    VALID --> CANCELLED: hoàn tiền / hủy sự kiện
```

## Chạy local

Yêu cầu: JDK 21, Node.js 20.19+ và Docker Compose. Maven Wrapper có sẵn trong `backend/`.

**1. PostgreSQL** — từ thư mục gốc:

```powershell
docker compose -f backend/docker-compose.yml up -d postgres
```

Compose local mở PostgreSQL tại `localhost:5433`. Cấu hình kết nối nằm trong `application-local.yml`; dùng biến môi trường để ghi đè khi cần.

Schema do **Flyway** dựng khi backend khởi động (`src/main/resources/db/migration`); Hibernate chỉ `validate`. Profile `local`/`sit` nạp thêm dữ liệu demo từ `db/seed/R__seed_demo.sql`. Thay đổi schema = thêm file `V{n}__mo_ta.sql`, không sửa file đã chạy. DB cũ tạo bằng `ddl-auto=update` được tự baseline ở V1 rồi chạy tiếp từ V2.

Muốn dùng Redis (khóa Redisson cho scheduler, cache chi tiết sự kiện): `docker compose up -d redis` và đặt `EVENTHUB_REDIS_ENABLED=true`. Bắt buộc bật khi chạy nhiều hơn một instance backend.

**2. Backend** — trong PowerShell, từ thư mục gốc:

```powershell
$env:SPRING_PROFILES_ACTIVE = 'local'
$env:JWT_SECRET = [Convert]::ToBase64String([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(48))
# Profile local có giá trị dev cho TICKET_QR_SECRET; môi trường khác bắt buộc đặt biến này.
cd backend
.\mvnw.cmd spring-boot:run
```

Các tên biến cấu hình được liệt kê trong [.env.example](.env.example). Khi chạy Maven trực tiếp, truyền biến qua shell/IDE; file `.env` không tự được Spring Boot nạp. Môi trường thanh toán/email cần thông tin riêng của nhà cung cấp.

**3. Frontend** — ở một terminal khác:

```powershell
cd frontend
npm ci
npm run dev
```

Swagger UI: `http://localhost:8080/swagger-ui.html` (bấm **Authorize**, dán access token từ `POST /api/v1/auth/login`).

Mở `http://localhost:5173`. Vite proxy `/api` đến backend tại `http://localhost:8080`. Đăng ký công khai tạo CUSTOMER; tài khoản có quyền ORGANIZER/ADMIN cần được chuẩn bị riêng trong môi trường thử.

## Kiểm thử

Backend, từ `backend/` với JDK 21:

```powershell
.\mvnw.cmd test
```

Frontend, từ `frontend/`:

```powershell
npm test
npm run build
```

Test PostgreSQL (40 test đồng thời, test migration Flyway) và test Redis tự dựng container bằng **Testcontainers** nếu máy có Docker. Không có Docker thì có thể trỏ tới DB thử riêng qua `EVENTHUB_CONCURRENCY_JDBC_URL`/`_USERNAME`/`_PASSWORD` (chỉ chấp nhận DB localhost tên `eventhub_concurrency*`) và Redis qua `EVENTHUB_TEST_REDIS_HOST`/`_PORT`. Không có cả hai thì các test này bị skip; đặt `EVENTHUB_REQUIRE_POSTGRES_TESTS=true` và `EVENTHUB_REQUIRE_REDIS_TESTS=true` (CI đã đặt) để skip thành lỗi.

- [Kiểm chứng booking/check-in](docs/project/concurrency-verification.md)
- [Kiểm chứng waitlist](docs/project/phase-8-verification.md)
- [Kịch bản tải k6 và cách chạy](load-test/README.md), [kết quả đã đo](load-test/results/README.md)
- [Workflow CI](.github/workflows/ci.yml)

## Phạm vi còn hoàn thiện

<details>
<summary>Trạng thái tích hợp và các hạng mục đang hoàn thiện</summary>

- VNPay mới chạy với sandbox. Lên production cần khóa merchant thật và đặt `VNPAY_API_URL` về API merchant thật.
- Bản demo công khai đã có cấu hình (`render.yaml`, profile `demo`, reset hằng đêm). Việc triển khai cần tài khoản Render/Vercel/VNPay của người sở hữu: xem [docs/deployment/demo.md](docs/deployment/demo.md).
- Trang Profile chưa nối đầy đủ các API cập nhật hồ sơ/đổi mật khẩu.
- Chưa có test E2E giao diện. Các luồng chính được kiểm qua test tích hợp HTTP trên PostgreSQL.
- Các mục tùy chọn chưa làm: đổi lịch sự kiện, duyệt organizer, phí nền tảng và quyết toán, mã ưu đãi, chuyển nhượng vé.

</details>

## Đọc tiếp

- [Thiết kế dữ liệu](docs/data/database-design.md)
- [Mô hình bảo mật](docs/security/security-model.md)
- [Các quyết định kiến trúc](docs/decisions/)
- [Giáo trình đi qua source](docs/learning/learning-path.md)

Tài liệu có ngày kiểm chứng riêng; một số snapshot lịch sử có thể chưa phản ánh source mới nhất. Dùng source, cấu hình và kết quả chạy tương ứng để xác minh hành vi hiện tại.
