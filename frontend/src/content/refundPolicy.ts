// Điều khoản hoàn tiền dùng chung cho Checkout và TermsModal. Khớp backend (mục 2.6–2.7):
// mỗi sự kiện có chính sách riêng, chụp vào đơn lúc mua; sự kiện bị hủy luôn hoàn 100%.
export const REFUND_POLICY_SHORT =
  "vé được hoàn theo chính sách hoàn vé của sự kiện tại thời điểm mua, và được hoàn 100% nếu sự kiện bị hủy";

export const REFUND_POLICY_DETAIL =
  "Bạn có thể hủy đơn khi đơn còn chờ thanh toán. Sau khi thanh toán, vé được hoàn theo chính sách của sự kiện " +
  "(Không hoàn khi đổi ý; Linh hoạt: hoàn 100% nếu trước giờ bắt đầu ít nhất 24 giờ; Tiêu chuẩn: hoàn 100% nếu trước ít nhất 7 ngày, " +
  "50% nếu trước ít nhất 48 giờ). Chính sách được ghi vào đơn lúc mua nên thay đổi về sau không ảnh hưởng đơn của bạn. " +
  "Gửi yêu cầu hoàn ở mục Đơn của tôi; vé đã dùng để vào cổng thì không hoàn được. " +
  "Nếu sự kiện bị hủy, EventHub tự động hoàn 100% cho mọi đơn đã thanh toán và báo qua email.";
