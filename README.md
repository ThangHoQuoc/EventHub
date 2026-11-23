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

Demo giao diện phụ thuộc backend và cấu hình tích hợp của môi trường triển khai.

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
| Khách hàng | Đăng ký/đăng nhập, khám phá sự kiện, đặt vé, theo dõi đơn, xem QR, tham gia waitlist và nhận offer |
| Nhà tổ chức | Tạo và quản lý sự kiện, cấu hình loại vé, công bố/hủy sự kiện, xem thống kê và check-in |
| Quản trị viên | Quản lý trạng thái tài khoản, xem thống kê và xác nhận thanh toán thủ công |

Backend có tích hợp tạo URL thanh toán VNPay, callback/IPN và gửi email vé/lời mời. Việc sử dụng phụ thuộc cấu hình của môi trường; code tích hợp không đồng nghĩa đã nghiệm thu với nhà cung cấp.

## Những bài toán kỹ thuật chính

- **Giữ tồn kho:** cập nhật có điều kiện trong database và kiểm tra số dòng bị ảnh hưởng để từ chối yêu cầu vượt số lượng còn lại.
- **Thứ tự truy cập dữ liệu:** xử lý các loại vé theo ID tăng dần để giảm nguy cơ deadlock khi đặt nhiều loại vé.
- **Chuyển trạng thái:** khóa Booking/Ticket khi xác nhận, hủy hoặc check-in; tác vụ nền xử lý booking và offer hết hạn.
- **Waitlist:** phát hành lời mời mua vé có thời hạn; kiểm tra lại tồn kho khi chấp nhận và chuyển thành booking.
- **Phân quyền:** JWT, vai trò và kiểm tra quyền sở hữu tài nguyên ở backend.
- **Kiểm thử cạnh tranh:** các bộ test PostgreSQL dùng transaction/connection độc lập để kiểm tra các tình huống booking, payment, check-in và waitlist.

`soldQuantity` hiện bao gồm cả vé đang được giữ bởi booking chờ thanh toán. Waitlist offer chưa giữ tồn kho; việc giữ chỗ diễn ra khi tạo booking. Xem [ADR về tồn kho](docs/decisions/ADR-003-current-inventory-semantics.md).

## Công nghệ

| Thành phần | Công nghệ |
| --- | --- |
| Backend | Java 21, Spring Boot 3.5, Spring MVC, Spring Security, Spring Data JPA/Hibernate |
| Database | PostgreSQL; H2 cho một phần kiểm thử |
| Frontend | React 19, TypeScript, Vite, React Router |
| Tích hợp | VNPay, Spring Mail, QR qua ZXing và thư viện frontend |
| Kiểm thử | JUnit 5, Mockito, Node test runner; kịch bản tải k6 |
| Đóng gói và CI | Maven Wrapper, Docker Compose, Nginx, GitHub Actions |

## Kiến trúc tổng quan

```mermaid
flowchart LR
    User[Khách hàng / Organizer / Admin] --> FE[React + TypeScript]
    FE --> API[Spring MVC + Spring Security]
    API --> Service[Nghiệp vụ + Transaction]
    Service --> DB[(PostgreSQL)]
    Service --> Payment[VNPay]
    Service --> Mail[SMTP]
    Jobs[Scheduler] --> Service
```

Backend tổ chức theo module nghiệp vụ, mỗi module có controller, DTO, service và repository. [Module index](docs/architecture/module-index.md) giúp lần theo source; [các luồng chính](docs/architecture/major-flows.md) giải thích tương tác giữa module.

## Chạy local

Yêu cầu: JDK 21, Node.js 20.19+ và Docker Compose. Maven Wrapper có sẵn trong `backend/`.

**1. PostgreSQL** — từ thư mục gốc:

```powershell
docker compose -f backend/docker-compose.yml up -d postgres
```

Compose local mở PostgreSQL tại `localhost:5433`. Cấu hình kết nối nằm trong `application-local.yml`; dùng biến môi trường để ghi đè khi cần. Không dùng database có dữ liệu quan trọng để thử seed hoặc kiểm thử phá hủy schema.

**2. Backend** — trong PowerShell, từ thư mục gốc:

```powershell
$env:SPRING_PROFILES_ACTIVE = 'local'
$env:JWT_SECRET = [Convert]::ToBase64String([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(48))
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

Các test PostgreSQL đồng thời chỉ chạy khi có `EVENTHUB_CONCURRENCY_JDBC_URL`, `EVENTHUB_CONCURRENCY_USERNAME` và `EVENTHUB_CONCURRENCY_PASSWORD`. Chúng dùng `create-drop`: chỉ trỏ đến database thử riêng tên `eventhub_concurrency*` trên localhost. Lệnh test mặc định có thể bỏ qua các bộ này; luôn kiểm tra số test skipped trong báo cáo.

- [Kiểm chứng booking/check-in](docs/project/concurrency-verification.md)
- [Kiểm chứng waitlist](docs/project/phase-8-verification.md)
- [Phạm vi và cách chạy kịch bản tải](load-test/README.md)
- [Workflow CI](.github/workflows/ci.yml)

## Phạm vi còn hoàn thiện

<details>
<summary>Trạng thái tích hợp và các hạng mục đang hoàn thiện</summary>


- Đối soát payment, chính sách hủy sự kiện/hoàn tiền và xử lý kết quả thanh toán đến muộn cần nghiệm thu thêm.
- Trang Profile chưa nối đầy đủ các API cập nhật hồ sơ/đổi mật khẩu.
- EventMatch hiện phân tích từ khóa và chấm điểm theo luật; chưa có tích hợp mô hình AI trong service hiện tại.
- Các lớp mang tên Redis cache/lock hiện lưu dữ liệu trong JVM; chưa phải cơ chế phân tán qua Redis.
- Cần tiếp tục hoàn thiện migration, kiểm thử E2E, cấu hình production và bằng chứng benchmark có thể tái lập.

Dockerfile và `docker-compose.prod.yml` là cấu hình đóng gói hiện có. Trước triển khai public, cần rà soát profile, secret và URL nhà cung cấp theo môi trường; repository không cam kết các giá trị mặc định phù hợp production.

</details>

## Đọc tiếp

- [Thiết kế dữ liệu](docs/data/database-design.md)
- [Mô hình bảo mật](docs/security/security-model.md)
- [Các quyết định kiến trúc](docs/decisions/)
- [Giáo trình đi qua source](docs/learning/learning-path.md)

Tài liệu có ngày kiểm chứng riêng; một số snapshot lịch sử có thể chưa phản ánh source mới nhất. Dùng source, cấu hình và kết quả chạy tương ứng để xác minh hành vi hiện tại.
