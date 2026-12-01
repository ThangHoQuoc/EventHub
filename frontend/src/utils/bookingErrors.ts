import { ApiError } from "../api/client";

/** Thông báo tiếng Việt cho các lỗi giới hạn đặt vé (mục 4.1); lỗi khác giữ nguyên thông báo. */
const BOOKING_LIMIT_MESSAGES: Record<number, string> = {
  1018: "Bạn đã đạt số vé tối đa cho sự kiện này (tính cả vé đang giữ và đã mua).",
  1019: "Bạn đang có một đơn chờ thanh toán cho sự kiện này. Hãy thanh toán hoặc hủy đơn đó trước khi đặt thêm.",
  1020: "Bạn đã để nhiều đơn hết hạn mà không thanh toán trong 24 giờ qua, nên tạm thời chưa đặt thêm được. Vui lòng thử lại sau.",
  1021: "Bạn thao tác quá nhanh. Vui lòng chờ một phút rồi thử lại.",
};

export function bookingErrorMessage(err: unknown, fallback: string): string {
  if (err instanceof ApiError && err.code !== undefined && BOOKING_LIMIT_MESSAGES[err.code]) {
    return BOOKING_LIMIT_MESSAGES[err.code];
  }
  return err instanceof Error && err.message ? err.message : fallback;
}
