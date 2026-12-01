import { ApiError } from "../api/client";

/** Thông báo tiếng Việt cho các lỗi giới hạn đặt vé (mục 4.1); lỗi khác giữ nguyên thông báo. */
const BOOKING_LIMIT_MESSAGES: Record<number, string> = {
  1018: "Bạn đã đạt số vé tối đa cho sự kiện này (tính cả vé đang giữ và đã mua).",
  1019: "Bạn đang có một đơn chờ thanh toán cho sự kiện này. Hãy thanh toán hoặc hủy đơn đó trước khi đặt thêm.",
  1020: "Bạn đã để nhiều đơn hết hạn mà không thanh toán trong 24 giờ qua, nên tạm thời chưa đặt thêm được. Vui lòng thử lại sau.",
  1021: "Bạn thao tác quá nhanh. Vui lòng chờ một phút rồi thử lại.",
  // Khung giờ bán, tồn kho và waitlist (mục 4.2–4.4).
  1031: "Loại vé này chưa tới giờ mở bán.",
  1032: "Loại vé này đã hết thời gian bán.",
  1033: "Ban tổ chức đang tạm dừng bán loại vé này.",
  1034: "Cần ít nhất một loại vé đang mở bán (không ẩn, không tạm dừng, còn hạn bán) trước khi xuất bản.",
  1035: "Số vé còn lại đang được dành cho người trong danh sách chờ. Bạn có thể tham gia danh sách chờ.",
  1036: "Không đủ vé cho số lượng bạn chọn. Vui lòng giảm số lượng hoặc tham gia danh sách chờ.",
  1037: "Không thể giảm số lượng thấp hơn số vé đã bán, đang giữ và đang mời từ danh sách chờ.",
  1038: "Loại vé này đã có đơn đặt nên không thể xóa. Hãy ẩn hoặc tạm dừng bán thay vì xóa.",
};

export function bookingErrorMessage(err: unknown, fallback: string): string {
  if (err instanceof ApiError && err.code !== undefined && BOOKING_LIMIT_MESSAGES[err.code]) {
    return BOOKING_LIMIT_MESSAGES[err.code];
  }
  return err instanceof Error && err.message ? err.message : fallback;
}
