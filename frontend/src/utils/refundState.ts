import type { EventCancellationStatus, RefundPolicy, RefundReason, RefundStatus } from "../api/refunds";

export const REFUND_POLICIES: RefundPolicy[] = ["NO_REFUND", "FLEXIBLE", "STANDARD"];

export function refundPolicyLabel(policy?: RefundPolicy): string {
  switch (policy) {
    case "FLEXIBLE": return "Linh hoạt";
    case "STANDARD": return "Tiêu chuẩn";
    default: return "Không hoàn khi đổi ý";
  }
}

/** Mô tả ngắn hiển thị cho khách ở trang sự kiện và checkout. */
export function refundPolicyDescription(policy?: RefundPolicy): string {
  switch (policy) {
    case "FLEXIBLE":
      return "Hoàn 100% nếu yêu cầu trước giờ bắt đầu ít nhất 24 giờ.";
    case "STANDARD":
      return "Hoàn 100% nếu yêu cầu trước ít nhất 7 ngày, 50% nếu trước ít nhất 48 giờ; sau đó không hoàn.";
    default:
      return "Vé đã thanh toán không được hoàn khi bạn đổi ý.";
  }
}

export const EVENT_CANCELLED_GUARANTEE = "Nếu sự kiện bị hủy, EventHub tự động hoàn 100% cho mọi đơn đã thanh toán.";

export function refundStatusLabel(status: RefundStatus): string {
  return ({
    REQUESTED: "Chờ duyệt",
    APPROVED: "Đã duyệt, chờ hoàn",
    REJECTED: "Bị từ chối",
    PROCESSING: "Đang hoàn qua cổng",
    SUCCEEDED: "Đã hoàn",
    FAILED: "Lỗi, cần xử lý tay",
  } as Record<RefundStatus, string>)[status] ?? status;
}

export function refundReasonLabel(reason: RefundReason): string {
  return ({
    NO_INVENTORY: "Thanh toán trễ, hết vé",
    EVENT_UNAVAILABLE: "Sự kiện ngừng bán khi đang trả tiền",
    DUPLICATE_PAYMENT: "Thanh toán trùng",
    CUSTOMER_REQUEST: "Khách yêu cầu",
    EVENT_CANCELLED: "Sự kiện bị hủy",
  } as Record<RefundReason, string>)[reason] ?? reason;
}

export function cancellationStatusLabel(status: EventCancellationStatus): string {
  return ({
    REQUESTED: "Chờ admin duyệt",
    APPROVED: "Đã duyệt, đang xử lý",
    REJECTED: "Bị từ chối",
    COMPLETED: "Đã hủy xong",
  } as Record<EventCancellationStatus, string>)[status] ?? status;
}

/** Thao tác admin được phép theo trạng thái (khớp RefundStatus.next() ở backend). */
export function refundActions(status: RefundStatus, reason: RefundReason) {
  return {
    approve: status === "REQUESTED",
    // Hoàn bắt buộc (hủy sự kiện, tiền về mà không giao được vé) không được từ chối.
    reject: status === "REQUESTED" && reason === "CUSTOMER_REQUEST",
    retry: status === "FAILED",
    markSucceeded: status === "APPROVED" || status === "FAILED" || status === "PROCESSING",
  };
}
