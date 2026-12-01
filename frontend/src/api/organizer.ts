import { fetchApi } from "./client";
import type { EventDto, TicketTypeDto, PageResponse } from "./events";
import type { TicketDto } from "./tickets";

export interface CreateEventPayload {
  title: string;
  description: string;
  thumbnailUrl?: string;
  category?: string;
  location: string;
  startAt: string;
  endAt: string;
  /** 1 đến 100; bỏ trống thì backend dùng mặc định 10. */
  maxTicketsPerCustomer?: number;
}

export interface CreateTicketTypePayload {
  name: string;
  description?: string;
  price: number;
  quantity: number;
}

export interface CheckInPayload {
  ticketCode?: string;
  qrPayload?: string;
}

export async function createEventApi(payload: CreateEventPayload): Promise<EventDto> {
  return fetchApi<EventDto>("/api/v1/events", {
    method: "POST",
    body: JSON.stringify(payload),
  });
}

export async function publishEventApi(eventId: string): Promise<EventDto> {
  return fetchApi<EventDto>(`/api/v1/events/${eventId}/publish`, {
    method: "POST",
  });
}

export async function cancelEventApi(eventId: string): Promise<EventDto> {
  return fetchApi<EventDto>(`/api/v1/events/${eventId}/cancel`, {
    method: "POST",
  });
}

export async function createTicketTypeApi(
  eventId: string,
  payload: CreateTicketTypePayload
): Promise<TicketTypeDto> {
  return fetchApi<TicketTypeDto>(`/api/v1/events/${eventId}/ticket-types`, {
    method: "POST",
    body: JSON.stringify(payload),
  });
}

export async function checkInTicketApi(payload: CheckInPayload): Promise<TicketDto> {
  return fetchApi<TicketDto>("/api/v1/tickets/check-in", {
    method: "POST",
    body: JSON.stringify(payload),
  });
}

// Tìm các sự kiện công khai PUBLISHED
export function searchEventsApi(page = 0, keyword = "") {
  const params = new URLSearchParams({ page: String(page), size: "10", sort: "createdAt,desc", keyword });
  return fetchApi<PageResponse<EventDto>>(`/api/v1/events?${params}`);
}

// Lấy danh sách sự kiện do chính Organizer tạo (bao gồm cả DRAFT, PUBLISHED, CANCELLED)
export function getMyEventsApi(params: { page?: number; size?: number; status?: string; keyword?: string } = {}) {
  const searchParams = new URLSearchParams();
  if (params.page !== undefined) searchParams.set("page", String(params.page));
  if (params.size !== undefined) searchParams.set("size", String(params.size));
  if (params.status) searchParams.set("status", params.status);
  if (params.keyword) searchParams.set("keyword", params.keyword);
  return fetchApi<PageResponse<EventDto>>(`/api/v1/events/my-events?${searchParams}`);
}

export function getEventApi(id: string) {
  return fetchApi<EventDto>(`/api/v1/events/${encodeURIComponent(id)}`);
}

export function updateEventApi(id: string, payload: Partial<CreateEventPayload>) {
  return fetchApi<EventDto>(`/api/v1/events/${encodeURIComponent(id)}`, { method: "PATCH", body: JSON.stringify(payload) });
}

export function updateTicketTypeApi(id: string, payload: Partial<CreateTicketTypePayload>) {
  return fetchApi<TicketTypeDto>(`/api/v1/events/ticket-types/${encodeURIComponent(id)}`, { method: "PATCH", body: JSON.stringify(payload) });
}

export function deleteTicketTypeApi(id: string) {
  return fetchApi<void>(`/api/v1/events/ticket-types/${encodeURIComponent(id)}`, { method: "DELETE" });
}
