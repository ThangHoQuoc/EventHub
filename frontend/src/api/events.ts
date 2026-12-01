import type { RefundPolicy } from "./refunds";
import { fetchApi } from "./client";

export interface EventDto {
  id: string;
  title: string;
  description: string;
  thumbnailUrl?: string;
  category?: string;
  location: string;
  startAt: string;
  endAt: string;
  status: "DRAFT" | "PUBLISHED" | "CANCELLED" | "COMPLETED";
  organizerId: string;
  /** Tối đa vé mỗi khách cho sự kiện (đang giữ + đã mua). */
  maxTicketsPerCustomer?: number;
  /** Chính sách hoàn vé khi khách đổi ý; sự kiện bị hủy luôn hoàn 100%. */
  refundPolicy?: RefundPolicy;
  createdAt: string;
  updatedAt: string;
}

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
}

export interface TicketTypeDto {
  id: string;
  eventId: string;
  name: string;
  description?: string;
  price: number;
  quantity: number;
  soldQuantity: number;
  availableQuantity?: number;
  /** Số vé đang giữ cho lời mời waitlist (mục 4.4). */
  offeredQuantity?: number;
  saleStartAt?: string | null;
  saleEndAt?: string | null;
  salesPaused?: boolean;
  hidden?: boolean;
  saleStatus?: TicketSaleStatus;
}

export type TicketSaleStatus = "ON_SALE" | "NOT_STARTED" | "ENDED" | "PAUSED";

export async function getPublicEvents(params: {
  page?: number;
  size?: number;
  sort?: string;
} = {}): Promise<PageResponse<EventDto>> {
  const searchParams = new URLSearchParams();
  if (params.page !== undefined) searchParams.set("page", String(params.page));
  if (params.size !== undefined) searchParams.set("size", String(params.size));
  if (params.sort) searchParams.set("sort", params.sort);

  const queryString = searchParams.toString();
  const endpoint = `/api/v1/events/public${queryString ? `?${queryString}` : ""}`;

  return fetchApi<PageResponse<EventDto>>(endpoint, {
    method: "GET",
  }, false);
}

export async function getPublicEventById(eventId: string): Promise<EventDto> {
  return fetchApi<EventDto>(`/api/v1/events/public/${eventId}`, {
    method: "GET",
  }, false);
}

export async function getEventTicketTypes(eventId: string): Promise<TicketTypeDto[]> {
  return fetchApi<TicketTypeDto[]>(`/api/v1/events/${eventId}/ticket-types`);
}

import type { Event } from "../types/event";

export function mapDtoToEvent(dto: EventDto, minPrice?: number): Event {
  let detectedCity: Event["city"] = "";
  const loc = dto.location || "";
  if (loc.includes("Hà Nội")) detectedCity = "Hà Nội";
  else if (loc.includes("Đà Nẵng")) detectedCity = "Đà Nẵng";
  else if (loc.includes("Cần Thơ")) detectedCity = "Cần Thơ";
  else if (loc.includes("Đà Lạt")) detectedCity = "Đà Lạt";
  else if (loc.includes("TP.HCM") || loc.includes("Hồ Chí Minh")) detectedCity = "TP.HCM";

  return {
    id: dto.id,
    title: dto.title,
    description: dto.description || "",
    city: detectedCity,
    location: dto.location,
    startAt: dto.startAt,
    endAt: dto.endAt,
    imageUrl: dto.thumbnailUrl || "",
    category: dto.category || "Sự kiện",
    tags: [dto.category || "Sự kiện", detectedCity],
    minPrice: minPrice ?? 0,
    priceKnown: minPrice !== undefined,
    status: dto.status,
    ticketAvailability: "UNKNOWN",
    maxTicketsPerCustomer: dto.maxTicketsPerCustomer,
    refundPolicy: dto.refundPolicy,
  };
}

export interface MatchedEventItemDto {
  id: string;
  title: string;
  description: string;
  thumbnailUrl?: string;
  category?: string;
  location: string;
  city?: string;
  startAt: string;
  endAt: string;
  minPrice: number;
  availableQuantity: number;
  matchScore: number;
  matchReason: string;
  tags: string[];
}

export interface ExtractedPreferencesDto {
  city?: string;
  category?: string;
  maxPrice?: number;
  timeRange?: string;
  rawPrompt?: string;
}

export interface EventMatchResponseDto {
  parsedPreferences: ExtractedPreferencesDto;
  matches: MatchedEventItemDto[];
  totalFound: number;
}

export async function matchEventsApi(prompt: string): Promise<EventMatchResponseDto> {
  return fetchApi<EventMatchResponseDto>("/api/v1/events/match", {
    method: "POST",
    body: JSON.stringify({ prompt }),
  }, false);
}
