export type EventStatus = "DRAFT" | "PUBLISHED" | "CANCELLED" | "COMPLETED";

export type TicketAvailability =
  | "UNKNOWN"
  | "AVAILABLE"
  | "LOW_STOCK"
  | "SOLD_OUT"
  | "WAITLIST_AVAILABLE";

export type Event = {
  id: string;
  title: string;
  description: string;
  city: "" | "TP.HCM" | "Hà Nội" | "Đà Nẵng" | "Cần Thơ" | "Đà Lạt";
  location: string;
  startAt: string;
  endAt: string;
  imageUrl: string;
  category: string;
  tags: string[];
  minPrice: number;
  priceKnown?: boolean;
  status: EventStatus;
  ticketAvailability: TicketAvailability;
  matchScore?: number;
  matchReason?: string;
  /** Tối đa vé mỗi khách cho sự kiện; không có thì backend dùng mặc định. */
  maxTicketsPerCustomer?: number;
  /** Chính sách hoàn vé khi khách đổi ý. */
  refundPolicy?: "NO_REFUND" | "FLEXIBLE" | "STANDARD";
};

export type EventMatchPreferences = {
  topic?: string;
  city?: string;
  dateRange?: string;
  maxBudget?: number;
  audienceLevel?: "beginner" | "intermediate" | "advanced";
  goal?: string;
};
