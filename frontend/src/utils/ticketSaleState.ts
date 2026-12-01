import type { TicketSaleStatus, TicketTypeDto } from "../api/events";
import type { CreateTicketTypePayload } from "../api/organizer";

export function saleStatusLabel(status?: TicketSaleStatus) {
  return ({ ON_SALE: "Đang bán", NOT_STARTED: "Chưa mở bán", ENDED: "Hết hạn bán", PAUSED: "Tạm dừng" } as const)[status ?? "ON_SALE"];
}

/** Loại vé bán được ngay lúc này (khách chỉ chọn được loại vé này). */
export function isOnSale(type: Pick<TicketTypeDto, "saleStatus">) {
  return !type.saleStatus || type.saleStatus === "ON_SALE";
}

/** Số vé không thể giảm xuống dưới: đã bán, đang giữ cho đơn chờ thanh toán và đang mời từ hàng chờ. */
export function minimumQuantity(type: Pick<TicketTypeDto, "soldQuantity" | "offeredQuantity">) {
  return (type.soldQuantity ?? 0) + (type.offeredQuantity ?? 0);
}

export interface TicketFormValues {
  name: string;
  description: string;
  price: string;
  quantity: string;
  /** Giá trị của input datetime-local, "" nếu bỏ trống. */
  saleStartAt: string;
  saleEndAt: string;
  hidden: boolean;
  salesPaused: boolean;
}

/**
 * Kiểm tra form loại vé trước khi gửi. Sau khi xuất bản vẫn sửa được nhưng không giảm dưới số đã bán/giữ/mời
 * (backend kiểm tra lại dưới khóa). Ô thời gian bỏ trống nghĩa là giữ nguyên giá trị cũ khi sửa.
 */
export function buildTicketPayload(
  values: TicketFormValues,
  editing?: Pick<TicketTypeDto, "soldQuantity" | "offeredQuantity">,
  eventEndAt?: string
): { payload: CreateTicketTypePayload } | { error: string } {
  const name = values.name.trim();
  const price = Number(values.price);
  const quantity = Number(values.quantity);
  if (!name) return { error: "Tên loại vé không được để trống." };
  if (!Number.isFinite(price) || price < 0 || values.price.trim() === "") {
    return { error: "Giá vé không được âm (nhập 0 cho vé miễn phí)." };
  }
  if (!Number.isInteger(quantity) || quantity < 1) return { error: "Số lượng phát hành là số nguyên dương." };
  if (editing && quantity < minimumQuantity(editing)) {
    return { error: `Không thể giảm dưới ${minimumQuantity(editing)} vé (đã bán, đang giữ và đang mời từ hàng chờ).` };
  }

  const start = values.saleStartAt ? new Date(values.saleStartAt) : undefined;
  const end = values.saleEndAt ? new Date(values.saleEndAt) : undefined;
  if ((start && Number.isNaN(start.getTime())) || (end && Number.isNaN(end.getTime()))) {
    return { error: "Thời gian mở bán không hợp lệ." };
  }
  if (start && end && start >= end) return { error: "Giờ mở bán phải trước giờ đóng bán." };
  if (end && eventEndAt && end > new Date(eventEndAt)) {
    return { error: "Giờ đóng bán không được sau giờ kết thúc sự kiện." };
  }

  const payload: CreateTicketTypePayload = {
    name,
    description: values.description,
    price,
    quantity,
    hidden: values.hidden,
    ...(start ? { saleStartAt: start.toISOString() } : {}),
    ...(end ? { saleEndAt: end.toISOString() } : {}),
    ...(editing ? { salesPaused: values.salesPaused } : {}),
  };
  return { payload };
}
