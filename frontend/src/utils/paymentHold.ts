/** Backend từ chối tạo link VNPay khi chỗ giữ còn ít hơn mức này (eventhub.payment.min-remaining-hold). */
export const MIN_SECONDS_TO_START_PAYMENT = 120;

export type HoldWindow = "open" | "closing" | "expired" | "unknown";

/** Số giây còn lại tới hạn giữ chỗ, làm tròn xuống, không âm. null nếu không có hoặc không đọc được mốc. */
export function secondsUntil(deadline: string | undefined | null, nowMs: number): number | null {
  if (!deadline) return null;
  const at = Date.parse(deadline);
  if (Number.isNaN(at)) return null;
  return Math.max(0, Math.floor((at - nowMs) / 1000));
}

/** "closing": còn chỗ nhưng không đủ thời gian để mở link VNPay mới. */
export function holdWindow(seconds: number | null): HoldWindow {
  if (seconds === null) return "unknown";
  if (seconds <= 0) return "expired";
  if (seconds < MIN_SECONDS_TO_START_PAYMENT) return "closing";
  return "open";
}

export function formatRemaining(seconds: number): string {
  const minutes = Math.floor(seconds / 60);
  return `${String(minutes).padStart(2, "0")}:${String(seconds % 60).padStart(2, "0")}`;
}

export type PaymentOutcome = "success" | "processing" | "failed" | "refund";

/**
 * Trạng thái hiển thị của trang kết quả. Hoàn tiền được ưu tiên: tiền đã về mà không có vé thì
 * phải nói rõ, không được hiện "thất bại, hãy thử lại" (khách sẽ trả tiền lần nữa).
 */
export function paymentOutcome(bookingStatus?: string, refundRequired?: boolean): PaymentOutcome {
  if (refundRequired) return "refund";
  if (bookingStatus === "CONFIRMED") return "success";
  if (bookingStatus === "CANCELLED" || bookingStatus === "EXPIRED") return "failed";
  return "processing";
}
