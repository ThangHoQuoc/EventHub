// Điều khoản hoàn tiền tạm thời, dùng chung cho Checkout và TermsModal.
// Phải khớp hành vi backend hiện tại: chỉ hủy được đơn PENDING_PAYMENT,
// chưa có luồng hoàn tiền tự động. Sửa lại khi làm Refund domain (Giai đoạn 2).
export const REFUND_POLICY_SHORT =
  "vé đã thanh toán không được hoàn tiền, trừ khi sự kiện bị hủy";

export const REFUND_POLICY_DETAIL =
  "Bạn có thể hủy đơn khi đơn còn chờ thanh toán. Sau khi thanh toán thành công và vé đã được phát hành, vé không được hoàn tiền. " +
  "Nếu sự kiện bị hủy, EventHub sẽ liên hệ qua email để hoàn tiền; hiện việc hoàn tiền được xử lý thủ công, chưa tự động.";
