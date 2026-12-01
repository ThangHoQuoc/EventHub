export type TicketType = {
  id: string;
  eventId: string;
  name: string;
  description: string;
  price: number;
  quantity: number;
  soldQuantity: number;
  availableQuantity: number;
  status: "AVAILABLE" | "LOW_STOCK" | "SOLD_OUT";
  /** Khung giờ bán / tạm dừng (mục 4.2); không có nghĩa là đang bán. */
  saleStatus?: "ON_SALE" | "NOT_STARTED" | "ENDED" | "PAUSED";
  saleStartAt?: string | null;
};
