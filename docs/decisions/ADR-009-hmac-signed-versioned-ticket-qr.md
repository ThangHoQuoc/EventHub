# ADR-009: QR vé ký HMAC, có phiên bản

## Trạng thái

Đã triển khai trong mục 3.1 (`TicketQrSigner`, migration V5).

## Bối cảnh

QR cũ chứa chuỗi dạng `EVENTHUB|TICKET|EVH-<bookingId>-<n>`. Biết một mã thì đoán được mã khác, và không có cách vô hiệu hóa một QR đã bị chụp màn hình hay chuyển cho người khác.

## Quyết định

- Payload QR có dạng `ticketId.eventId.version.mac`, trong đó `mac` là 16 byte đầu của `HMAC-SHA256(TICKET_QR_SECRET, "EH1|ticketId|eventId|version")`, mã hóa base64url.
- Khóa `TICKET_QR_SECRET` (ít nhất 32 ký tự) chỉ lấy từ biến môi trường. Thiếu khóa thì ứng dụng không khởi động.
- Khách có thể **cấp lại QR**: `version` tăng lên, QR cũ bị từ chối dù chữ ký vẫn đúng.
- Khi check-in, hệ thống kiểm tra chữ ký, đúng sự kiện, đúng phiên bản, rồi khóa hàng Ticket trước khi chuyển `VALID → USED`.
  - Mọi lượt quét, kể cả bị từ chối, đều được ghi `check_in_logs`.
  - Một lượt quét nhầm có thể hoàn tác trong một khoảng ngắn.
- Nhân viên soát vé là tài khoản khách được mời vào đúng sự kiện (`event_staff`), không cần quyền organizer.

## Hệ quả

- Không làm giả hay đoán được QR nếu không có khóa. QR bị lộ thì khách tự vô hiệu hóa được.
- Đổi `TICKET_QR_SECRET` làm **mọi** QR cũ hết hiệu lực, nên khách phải mở lại vé để lấy QR mới. Đây là đánh đổi có chủ ý.
- QR vẫn là QR tĩnh: người đã có QR hợp lệ mới nhất vẫn dùng được. Với sự kiện lớn, bước tiếp theo là QR động (thay đổi theo thời gian) trong app.

## Bằng chứng

`TicketQrSignerTest` và `CheckInFlowTest` kiểm tra các trường hợp:

- QR bị sửa một ký tự.
- QR kiểu cũ.
- QR cũ sau khi cấp lại.
- Vé của sự kiện khác.
- Quét hai lần.
- Hoàn tác một lượt quét.
