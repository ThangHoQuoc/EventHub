# Bản demo công khai

Mục 5.2 của kế hoạch nâng cấp. Mục tiêu: người chưa biết dự án làm được trọn luồng **mua vé → nhận vé QR → check-in** trong khoảng 3 phút.

## Thành phần

| Thành phần | Nơi chạy | Cấu hình trong repo |
|---|---|---|
| Backend Spring Boot (profile `demo`) | Render, web service Docker | `render.yaml`, `backend/Dockerfile`, `application-demo.yml` |
| PostgreSQL 16 | Render Postgres | `render.yaml` |
| Frontend React | Vercel | `frontend/vercel.json` |
| Reset dữ liệu hằng đêm | GitHub Actions | `.github/workflows/demo-reset.yml` |

Bản demo chạy **một** instance backend nên tắt Redis (`EVENTHUB_REDIS_ENABLED=false`): khóa scheduler và rate limit trong bộ nhớ là đủ. Khi chạy từ hai instance trở lên, thêm Redis và bật biến này (xem `docker-compose.prod.yml`).

Profile `demo` nạp ba nhóm migration:

- `db/migration`: schema.
- `db/seed`: sự kiện và đơn mẫu.
- `db/demo`: tài khoản demo và một sự kiện "đang mở cổng" để thử check-in bất cứ lúc nào.

## Tài khoản demo

Tất cả dùng chung một mật khẩu do người triển khai chọn. Repo chỉ biết bản bcrypt, đặt qua biến `DEMO_PASSWORD_HASH`.

| Vai trò | Email | Dùng để |
|---|---|---|
| Khách hàng | `nguyenvana@gmail.com` (và 3 tài khoản khách mẫu khác) | Mua vé, xem vé QR, hoàn vé |
| Nhà tổ chức | `organizer@eventhub.vn` | Tạo sự kiện, cấu hình vé, xem dashboard, hủy sự kiện |
| Quản trị viên | `demo-admin@eventhub.vn` | Duyệt hoàn tiền, duyệt hủy sự kiện, đối soát, thống kê sàn |
| Nhân viên soát vé | `demo-staff@eventhub.vn` | Quét QR tại cổng của sự kiện được phân công |

Người xem cũng có thể tự đăng ký tài khoản khách mới.

## Luồng 3 phút cho người xem

1. Đăng nhập `nguyenvana@gmail.com`, mở sự kiện **EventHub Demo: Mua vé và check-in thử**, chọn **Vé miễn phí** rồi đặt. Đơn được xác nhận ngay và vé được phát.
   - Muốn thử thanh toán thì chọn **Vé VNPay sandbox** và dùng thẻ thử trong tài liệu sandbox của VNPay.
2. Mở **Vé của tôi** để thấy mã QR đã ký.
3. Đăng xuất, đăng nhập `demo-staff@eventhub.vn`, vào trang check-in của sự kiện demo, rồi quét QR (hoặc nhập mã vé). Kết quả là **OK**; quét lần hai sẽ báo **Đã sử dụng**, kèm người quét và thời điểm quét.

Sự kiện demo được tạo lại sau mỗi lần reset, bắt đầu sau 1 giờ và kéo dài 25 giờ. Cổng check-in mở trước giờ bắt đầu 3 giờ, nên lúc nào trong ngày cũng thử được.

Luồng này đã được chạy lại qua API trên profile `demo` với DB trống: đăng nhập cả 4 vai trò, đặt vé miễn phí, lấy QR từ `GET /api/v1/tickets`, nhân viên quét và nhận kết quả `OK`.

## Các bước triển khai (người sở hữu tài khoản thực hiện)

Các bước sau cần tài khoản Render, Vercel, VNPay sandbox và quyền admin repo GitHub, nên không tự động hóa được từ repo.

1. **Tạo mật khẩu demo** rồi lấy bcrypt (Spring nhận cả `$2a$` và `$2y$`):
   ```bash
   htpasswd -bnBC 10 "" 'mat-khau-demo-cua-ban' | tr -d ':\n'
   ```
2. **Render → New → Blueprint**, chọn repo. Render đọc `render.yaml` và tạo DB cùng service `eventhub-demo-api`.
   - `JWT_SECRET` và `TICKET_QR_SECRET` do Render tự sinh.
   - Các biến cần nhập tay:
     - `DEMO_PASSWORD_HASH`: kết quả ở bước 1.
     - `VNPAY_TMN_CODE`, `VNPAY_HASH_SECRET`: khóa **sandbox** từ tài khoản VNPay sandbox. Để trống thì chỉ vé miễn phí hoạt động.
     - `VNPAY_RETURN_URL`: `https://<frontend>/payment/result`.
     - `APP_FRONTEND_URL`: `https://<frontend>`, dùng cho link trong email.
3. **Vercel → Import Project**, đặt Root Directory là `frontend` và biến `VITE_API_BASE_URL=https://eventhub-demo-api.onrender.com`.
4. **VNPay sandbox:** khai báo IPN URL là `https://eventhub-demo-api.onrender.com/api/v1/payments/vnpay-ipn`.
5. **Reset hằng đêm:** thêm 2 secret cho repo.
   - `DEMO_DATABASE_URL`: External Database URL của DB demo trên Render.
   - `RENDER_DEPLOY_HOOK_URL`: Settings → Deploy Hook của service backend.
   
   Workflow chạy lúc 02:00 giờ Việt Nam, hoặc chạy tay bằng *Run workflow*. Nó chỉ xóa khi DB có tài khoản `demo-admin@eventhub.vn`, để tránh trỏ nhầm sang DB thật.
6. Gắn link frontend vào README và CV.

## Giới hạn của gói miễn phí

- Web service miễn phí của Render ngủ sau một lúc không có truy cập. Lần mở đầu tiên có thể mất gần một phút để khởi động.
- Postgres miễn phí của Render có thời hạn. Khi hết hạn cần tạo lại DB hoặc nâng gói.
- Email tắt mặc định (`APP_MAIL_ENABLED=false`): email vẫn đi qua outbox nhưng chỉ được ghi log, không gửi thật. Muốn gửi thật thì cấu hình SMTP (`SPRING_MAIL_*`) và `APP_MAIL_ENABLED=true`.
- Số liệu hiệu năng của bản demo trên gói miễn phí **không** dùng làm bằng chứng tải. Bằng chứng tải nằm ở [load-test/results](../../load-test/results/README.md).
