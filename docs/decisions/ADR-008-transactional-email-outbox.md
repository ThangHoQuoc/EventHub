# ADR-008: Gửi email qua transactional outbox

## Trạng thái

Đã triển khai trong mục 2.6–2.7 (bảng `outbox_messages`, migration V6).

## Bối cảnh

Trước đây email (vé, xác nhận thanh toán, lời mời hàng chờ, hủy sự kiện) được gửi ngay trong luồng xử lý. Có hai kiểu lỗi:

- Email đã đi nhưng transaction rollback. Khách nhận vé cho một đơn không tồn tại.
- Transaction commit nhưng gửi SMTP lỗi hoặc tiến trình chết giữa chừng. Khách trả tiền mà không nhận email, và không có gì để gửi lại.

## Quyết định

- Mọi email được ghi thành một dòng `outbox_messages` **trong cùng transaction** với thay đổi nghiệp vụ. Dòng này có `dedupe_key`, ví dụ `event-cancelled:<bookingId>`, để cùng một sự kiện nghiệp vụ không sinh hai email.
- `OutboxDispatcher` là job nền. Nó lấy từng dòng `PENDING` đã tới hạn bằng khóa hàng, gửi, rồi đánh dấu `SENT`.
- Gửi lỗi thì tăng `attempts` và lùi `next_attempt_at` theo cấp số nhân (1, 2, 4… phút). Sau `eventhub.outbox.max-attempts` lần (mặc định 8) thì chuyển `FAILED` và ghi lại lỗi cuối để xử lý tay.
- Job bị tắt bằng `eventhub.jobs.enabled=false` (khi test). Khi chạy nhiều instance, khóa hàng ngăn hai instance gửi cùng một dòng.

## Hệ quả

- Giao hàng **ít nhất một lần** (at-least-once). Tiến trình có thể chết sau khi SMTP nhận thư nhưng trước khi kịp ghi `SENT`, nên hiếm khi khách nhận trùng email. Nội dung email được thiết kế để nhận trùng vẫn vô hại.
- Email đi trễ tối đa một chu kỳ job so với lúc commit.
- Có dấu vết: biết email nào chưa đi, lỗi gì, đã thử mấy lần.

## Bằng chứng

- `OutboxDispatcherTest`:
  - Gửi dòng đến hạn rồi đánh dấu `SENT`.
  - SMTP lỗi thì thử lại với backoff, đến giới hạn thì chuyển `FAILED`.
  - Bỏ qua dòng mà instance khác đã gửi.
- `EmailServiceImplTest` kiểm tra rằng các loại email được ghi vào outbox đúng người nhận và đúng nội dung.
