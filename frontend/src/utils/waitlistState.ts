import type { WaitlistEntryStatus, WaitlistOfferStatus } from "../api/waitlist";

export const offerStatusLabel = (status: WaitlistOfferStatus) => ({CREATED:"Có lời mời",ACCEPTED:"Đã chấp nhận",SKIPPED:"Đã bỏ qua",EXPIRED:"Đã hết hạn",CONVERTED_TO_BOOKING:"Đã tạo đơn"})[status] ?? status;
export const entryStatusLabel = (status: WaitlistEntryStatus) => ({WAITING:"Đang chờ",OFFERED:"Đã có lời mời",CONVERTED:"Đã tạo đơn",SKIPPED:"Đã bỏ qua",EXPIRED:"Đã hết hạn",CANCELLED:"Đã hủy"})[status] ?? status;
export function canActOnOffer(offer: {status: WaitlistOfferStatus; expiresAt: string}, now = Date.now()) {
  return offer.status === "CREATED" && Date.parse(offer.expiresAt) > now;
}

/** Chỉ rời được khi còn đang chờ hoặc đang có lời mời chưa xử lý. */
export function canLeaveWaitlist(entry: {status: WaitlistEntryStatus}) {
  return entry.status === "WAITING" || entry.status === "OFFERED";
}

export function waitlistPositionLabel(entry: {status: WaitlistEntryStatus; position?: number | null}) {
  if (entry.status !== "WAITING" || !entry.position || entry.position < 1) return "";
  return entry.position === 1 ? "Bạn là người kế tiếp trong hàng chờ" : `Vị trí thứ ${entry.position} trong hàng chờ`;
}
