# Kiểm thử tải và tính nhất quán của booking

Thư mục này chứa kịch bản k6 tham khảo cho luồng đặt vé. Đây chưa phải bộ benchmark đã được nghiệm thu.

## Phạm vi bằng chứng

Repository chưa có artifact đo gốc đi kèm các con số 320+ RPS, p95 128 ms hoặc tỷ lệ lỗi 0% từng ghi trong tài liệu này. Không dùng các con số đó trong CV hoặc mô tả khả năng chịu tải cho đến khi tái lập và lưu kết quả. Không có một ngưỡng SLA chung được chứng minh cho dự án.

Các ngưỡng trong script là mục tiêu thử nghiệm, không phải số liệu hệ thống đã đạt. Kiểm thử cạnh tranh ở database và kiểm thử tải HTTP cung cấp các loại bằng chứng khác nhau.

## Kịch bản k6 hiện tại

`booking-stress-test.js` tăng tải đến 80 virtual users, gọi API sự kiện và tạo booking. Trước khi sử dụng cần kiểm tra các giới hạn sau:

- Event ID và TicketType ID đang cố định trong script, phải khớp dữ liệu thử.
- Token mặc định là placeholder; cần `TEST_TOKEN` hợp lệ của CUSTOMER. Không ghi token vào repository hoặc artifact public.
- Lệnh đọc sự kiện hiện chưa gửi token trong khi endpoint đó yêu cầu xác thực; cần điều chỉnh trước khi coi là bài đo hợp lệ.
- Script gom lỗi 400/409 thành từ chối hết vé mà chưa kiểm tra mã lỗi nghiệp vụ.
- Counter mang tên oversell hiện đếm phản hồi 5xx; nó không đối chiếu tồn kho/booking trong database và không chứng minh overselling bằng 0.

Chỉ chạy trên môi trường thử có thể khôi phục dữ liệu. Kịch bản tạo booking thật và làm thay đổi tồn kho.

Sau khi sửa các giới hạn trên, từ thư mục gốc, với k6 đã được cài và biến `TEST_TOKEN` có sẵn trong shell:

```powershell
$env:API_URL = 'http://localhost:8080'
k6 run --summary-export=tmp/k6-summary.json load-test/booking-stress-test.js
```

Tạo thư mục output trước khi xuất báo cáo. Không đưa credential hay dữ liệu tài khoản thật vào bản kết quả chia sẻ.

## Kiểm thử đồng thời PostgreSQL

`BookingConcurrencyTest` và `WaitlistConcurrencyTest` kiểm tra các tình huống chuyển trạng thái trên transaction/connection độc lập.

Chuẩn bị database thử riêng trên localhost có tên `eventhub_concurrency*`, rồi cung cấp:

- `EVENTHUB_CONCURRENCY_JDBC_URL`
- `EVENTHUB_CONCURRENCY_USERNAME`
- `EVENTHUB_CONCURRENCY_PASSWORD`

Các test dùng `create-drop`, không được trỏ vào database ứng dụng. Từ `backend/`:

```powershell
.\mvnw.cmd '-Dtest=BookingConcurrencyTest,WaitlistConcurrencyTest' test
```

Thiếu biến kích hoạt, test có thể bị skipped dù Maven báo thành công. Các biên bản có ngày và phạm vi riêng nằm trong [kiểm chứng concurrency](../docs/project/concurrency-verification.md) và [Phase 8](../docs/project/phase-8-verification.md).

## Thông tin cần có trong một báo cáo đo

Ghi commit SHA, thời điểm chạy, cấu hình máy/container, phiên bản Java/PostgreSQL, kích thước dữ liệu, cấu hình pool, kịch bản và thời lượng tải. Lưu summary thô, latency theo endpoint, throughput, tỷ lệ lỗi kỹ thuật và từ chối nghiệp vụ riêng biệt. Đối chiếu tồn kho, booking và vé sau chạy trước khi kết luận về tính nhất quán.
