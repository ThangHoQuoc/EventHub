# Kết quả đo tải đã lưu

Mỗi thư mục là một lần chạy `run-load-test.sh`, đặt tên theo `<thời điểm UTC>-<commit>`. Mỗi thư mục có:

- `report.md`: bảng tóm tắt.
- `environment.txt`: máy, phiên bản và cấu hình backend.
- `k6-summary.json`: số liệu thô của k6.
- `reconcile.json`: kết quả truy vấn đối chiếu DB (`reconcile.sql`).
- `k6-output.txt`: log console của k6.

## Bảng kết quả

Kịch bản **mở bán vé**: N khách khác nhau (mỗi khách một tài khoản, một token) cùng gửi một đơn 1 vé vào một loại vé có 100 chỗ. Số yêu cầu luôn lớn hơn số vé.

| Lần chạy | Khách tranh mua | Vé | Đặt thành công | Từ chối hết vé (mã 1036) | Lỗi kỹ thuật | Tạo đơn p50 / p95 / p99 | **Bán vượt theo DB** | Lệch `sold_quantity` |
|---|---|---|---|---|---|---|---|---|
| [20261201T170753Z](20261201T170753Z-ef605f7/report.md) | 300 | 100 | 100 | 200 | 0 | 582 / 1267 / 1476 ms | **0** | 0 |
| [20261201T170815Z](20261201T170815Z-ef605f7/report.md) | 1000 | 100 | 100 | 900 | 0 | 1083 / 1657 / 1865 ms | **0** | 0 |

Trong cả hai lần, `reconcile.sql` cho thấy 100 vé đang giữ trong `booking_items` thuộc đúng 100 khách khác nhau, bằng `quantity` và bằng `sold_quantity` của loại vé.

## Điều kiện đo

- Commit `ef605f7`, ngày 01/12/2026.
- Một container đám mây 4 vCPU (Intel Xeon 2.10GHz), 15 GiB RAM.
- **Backend, PostgreSQL 16 và k6 chạy cùng một máy**, gọi nhau qua localhost.
- Backend chạy `java -jar` với profile `prod`, OpenJDK 21, HikariCP 10 kết nối (mặc định), các job nền bật, không dùng Redis.

## Cách đọc đúng

- Kết luận chính là **tính nhất quán**: số vé bán ra không vượt số vé có, và điều này được chứng minh bằng truy vấn DB sau khi chạy, không phải bằng việc đếm lỗi 5xx.
- Độ trễ là độ trễ khi mọi yêu cầu tranh **cùng một dòng** `ticket_types`, nên các yêu cầu bị xếp hàng qua khóa hàng của PostgreSQL. Con số này còn chịu ảnh hưởng của việc k6 dùng chung CPU với backend. Đây **không** phải số liệu throughput chung của hệ thống, và không so được với một bài đo trên máy riêng.
- `http_reqs` trong `k6-summary.json` gồm cả các request đăng ký và đăng nhập ở bước `setup()`, nên không dùng làm RPS.

## Câu dùng được cho CV

> Load test k6: 1.000 khách đồng thời tranh 100 vé, đối chiếu DB sau khi chạy cho 0 vé bán vượt, 0 lỗi 5xx (kết quả và điều kiện đo lưu trong repo).
