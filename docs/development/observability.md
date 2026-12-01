# Quan sát hệ thống

Mục 1.6 của kế hoạch nâng cấp. Mục tiêu: truy được một đơn đặt vé từ đầu đến cuối trong log bằng một id, và đếm được số đơn tạo, hết hạn, thanh toán.

## requestId và bookingId trong log

- Mỗi request HTTP có một `requestId`, do `RequestIdFilter` gắn.
  - Nếu client gửi header `X-Request-Id` hợp lệ thì dùng lại. Hợp lệ nghĩa là dài 8–64 ký tự, chỉ gồm chữ, số, `.`, `_`, `-`.
  - Nếu không thì server tự sinh.
  - Id được trả lại trong header `X-Request-Id`, để khách hàng hoặc CSKH báo lại khi có lỗi.
- Mỗi lượt chạy job định kỳ cũng có id riêng, dạng `job-<id>`. Ví dụ: hết hạn đơn, đối soát, hoàn tiền, outbox.
- Khi code đang xử lý một đơn, log mang thêm `bookingId`. Các luồng có gắn bookingId:
  - tạo đơn và hủy đơn;
  - tạo link thanh toán;
  - ghi nhận IPN, trang trả về và đối soát;
  - hết hạn đơn.

Định dạng log theo profile:

| Profile | Định dạng | Ví dụ |
|---|---|---|
| local, sit, test | Chữ | `INFO ... [obs-check-0001 8c11cd5e-...] c.e.e.b.s.Impl.BookingServiceImpl : Booking created: ...` |
| prod, demo | JSON (Logstash) | `{"message":"Booking created: ...","requestId":"obs-check-0001","bookingId":"8c11cd5e-...",...}` |

Truy một đơn:
- Lọc log theo `bookingId` để thấy cả luồng của đơn: tạo đơn, tạo link, IPN hoặc đối soát, rồi xác nhận hoặc hết hạn.
- Lọc theo `requestId` để thấy mọi dòng log của một request.

Profile prod để log của package `com.eventhub.eventhub_backend` ở mức INFO. Có thể đổi bằng biến `LOG_LEVEL_APP`.

## Metrics

Xem tại `/actuator/metrics/<tên>`. Chỉ tài khoản ADMIN gọi được. `/actuator/health` và `/actuator/info` vẫn công khai.

| Tên | Tag | Ý nghĩa |
|---|---|---|
| `eventhub.booking.created` | `type` = free/paid, `source` = direct/waitlist | Đơn đã tạo (đếm sau commit) |
| `eventhub.booking.rejected` | `reason` = mã lỗi, ví dụ `NOT_ENOUGH_TICKETS`, `TOO_MANY_REQUESTS` | Yêu cầu đặt vé bị từ chối theo nghiệp vụ |
| `eventhub.booking.expired` | | Đơn hết hạn giữ chỗ mà chưa thanh toán |
| `eventhub.booking.cancelled` | | Đơn chờ thanh toán do khách tự hủy |
| `eventhub.payment.settled` | `result` = trạng thái attempt (SUCCESS, SUCCESS_LATE, FAILED, REFUND_REQUIRED), `duplicate` = true/false | Kết quả ghi nhận thanh toán từ cổng. `duplicate=true` là IPN hoặc trang trả về gửi lặp, không làm thay đổi gì |

Health check của DB luôn bật. Health check của Redis chỉ bật khi `EVENTHUB_REDIS_ENABLED=true`. Chi tiết từng thành phần chỉ hiện cho người dùng đã đăng nhập.

## Bằng chứng trong test

- `VnpayPaymentFlowTest.paymentFlowIsTraceableInLogsAndCountedInMetrics`: dòng log tạo link mang cả requestId và bookingId; dòng log IPN mang bookingId; bộ đếm thanh toán tách lần đầu và lần lặp.
- `RequestIdFilterTest`: id được sinh, dùng lại và xóa khỏi MDC sau request; header chứa xuống dòng bị thay.
- `CheckInFlowTest.metricsAreAdminOnlyHealthIsPublicAndEveryResponseCarriesRequestId`.
- `BookingServiceImplTest`: bộ đếm tạo đơn, từ chối, hết hạn.
