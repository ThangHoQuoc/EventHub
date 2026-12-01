# ADR-007: Khóa hàng PostgreSQL là nguồn sự thật cho tồn kho, Redis chỉ là lớp phụ

## Trạng thái

Đã triển khai (giai đoạn 1–4 của kế hoạch nâng cấp). Kiểm chứng bằng test đồng thời trên PostgreSQL và bằng load test k6 ngày 01/12/2026.

## Bối cảnh

Lúc mở bán, hàng trăm yêu cầu tranh **cùng một dòng** `ticket_types`. Có hai hướng chống bán vượt:

1. Khóa phân tán trong Redis (Redisson) quanh đoạn kiểm tra rồi trừ tồn kho.
2. Để database tự tuần tự hóa: cập nhật có điều kiện và khóa hàng (`SELECT … FOR UPDATE`) trong cùng transaction ghi đơn.

Khóa Redis có thể hết hạn khi tiến trình giữ khóa bị dừng lâu (GC, mạng), trong khi transaction vẫn chưa commit. Khi đó hai tiến trình cùng nghĩ mình giữ khóa. Khóa Redis cũng không gắn với commit hay rollback của database.

## Quyết định

- Tồn kho chỉ thay đổi trong transaction của database:
  - `reserveAvailableQuantity` là `UPDATE … WHERE quantity - sold - offered >= :q`, và kiểm tra số dòng bị ảnh hưởng.
  - Các chuyển trạng thái Booking, PaymentAttempt, Refund và Ticket lấy khóa hàng trước khi đọc trạng thái.
- Thứ tự khóa cố định: Booking → PaymentAttempt/Refund → TicketType, các TicketType theo id tăng dần, để tránh deadlock.
- Chọn khóa bi quan thay vì optimistic (`@Version`): lúc mở bán, tranh chấp rất cao, nên retry của optimistic lock sẽ thành bão request.
- Redis (Redisson) chỉ dùng cho những việc không quyết định đúng sai của tồn kho:
  - Khóa để scheduler chỉ chạy trên một instance.
  - Rate limit.
  - Cache.
  
  Tắt Redis (một instance) thì dùng bản trong bộ nhớ.
- Gọi cổng thanh toán (VNPay) luôn **ngoài** transaction. Transaction chỉ dùng để giữ chỗ và ghi kết quả, không giữ khóa trong lúc chờ mạng.

## Hệ quả

- Đúng đắn không phụ thuộc Redis. Redis sập thì chỉ mất cache và khóa scheduler, không gây bán vượt.
- Mọi yêu cầu vào cùng một loại vé được xếp hàng qua khóa hàng. Độ trễ tăng theo số người tranh cùng lúc: p95 khoảng 1,7 giây khi 1.000 khách tranh 100 vé trên một máy 4 vCPU. Đây là cái giá chấp nhận được với quy mô mục tiêu (sự kiện 50 đến vài nghìn khách).
- Nếu cần quy mô concert, hướng tiếp theo là chia tồn kho thành nhiều dòng (bucket) hoặc dùng hàng đợi vào cửa, không phải đổi sang khóa Redis.

## Bằng chứng

- `BookingConcurrencyTest`, `WaitlistConcurrencyTest`: các cặp thao tác tranh chấp trên connection riêng, quan sát lock waiter của PostgreSQL thay vì dùng `sleep`.
- `load-test/results/`: 300 và 1.000 khách đồng thời tranh 100 vé. Truy vấn đối chiếu DB cho 0 vé bán vượt và 0 lệch `sold_quantity`.
- Liên quan: [ADR-002](ADR-002-booking-inventory-reservation.md), [ADR-005](ADR-005-booking-and-checkin-concurrency.md).
