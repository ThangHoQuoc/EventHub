# Kiểm thử tải và tính nhất quán của booking

Thư mục này chứa kịch bản k6 cho luồng đặt vé, truy vấn đối chiếu DB và các kết quả đã đo.

## Phạm vi bằng chứng

Chỉ các con số có thư mục kết quả trong `results/` (kèm commit, máy và truy vấn đối chiếu DB) mới được dùng. Kiểm thử cạnh tranh ở database (test JUnit) và kiểm thử tải HTTP (k6) là hai loại bằng chứng khác nhau.

## Kịch bản k6: mở bán vé (mục 5.1)

`booking-stress-test.js` mô phỏng một đợt mở bán: N khách khác nhau cùng đặt vào một loại vé có ít chỗ hơn N.

- Ở `setup()`, script tự tạo sự kiện và loại vé qua API, rồi xuất bản. ID lấy từ phản hồi, không cố định trong script.
- Mỗi khách có tài khoản và token riêng, sinh ngay trong lần chạy. Không có token nào trong repo.
- Mỗi kết quả được phân loại theo mã lỗi nghiệp vụ trong body (`code`): thành công, hết vé (1035/1036), từ chối khác, và lỗi kỹ thuật (5xx/timeout).
- Script **không** tự kết luận về bán vượt. Kết luận đó đến từ `reconcile.sql`: truy vấn đối chiếu `quantity`, `sold_quantity` với tổng `booking_items` đang giữ hoặc đã trả tiền.

`run-load-test.sh` chạy trọn bộ:

1. Tạo một organizer thử và nâng role bằng SQL.
2. Chạy k6.
3. Chạy truy vấn đối chiếu.
4. Ghi `report.md`, `environment.txt` (commit, CPU, RAM, phiên bản, cấu hình pool), `k6-summary.json` và `reconcile.json` vào `results/<thời điểm>-<commit>/`.

Script thoát với mã khác 0 khi đối chiếu DB thất bại.

**Chỉ chạy trên DB thử có thể bỏ dữ liệu.** Script tạo tài khoản, sự kiện và đơn thật.

```bash
# Backend đang chạy và trỏ vào DB thử; DATABASE_URL là DB đó.
DATABASE_URL=postgresql://user:pass@127.0.0.1:5432/eventhub_loadtest \
CUSTOMERS=1000 STOCK=100 BACKEND_PROFILE=prod NOTES="mô tả máy" \
  ./load-test/run-load-test.sh
```

Chạy backend với `EVENTHUB_LOGIN_MAX_PER_IP=100000`: script đăng nhập mọi khách từ cùng một IP, vượt hạn mức mặc định (100 lần mỗi 15 phút).

Kết quả đã đo và cách đọc: [results/README.md](results/README.md). Các con số 320+ RPS và p95 128 ms từng ghi trước đây chưa từng có artifact đo, nên **không** dùng.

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
