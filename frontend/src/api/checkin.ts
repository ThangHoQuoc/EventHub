import { fetchApi } from "./client";

export type CheckInResultCode =
  | "OK"
  | "ALREADY_USED"
  | "WRONG_EVENT"
  | "CANCELLED"
  | "NOT_FOUND"
  | "INVALID_QR"
  | "TOO_EARLY"
  | "EVENT_CLOSED"
  | "UNDONE";

export interface CheckInResultDto {
  result: CheckInResultCode;
  message: string;
  eventId: string;
  ticketId?: string;
  ticketCode?: string;
  ticketTypeName?: string;
  customerName?: string;
  ticketEventTitle?: string;
  checkedInAt?: string;
  checkedInByName?: string;
  undoableUntil?: string;
  opensAt?: string;
}

export type CheckInAccess = "OWNER" | "STAFF" | "ADMIN";

export interface CheckInEventDto {
  id: string;
  title: string;
  location: string;
  startAt: string;
  endAt: string;
  opensAt: string;
  status: string;
  access: CheckInAccess;
  issuedTickets: number;
  checkedInTickets: number;
}

export type EventStaffStatus = "INVITED" | "ACTIVE" | "REVOKED";

export interface EventStaffDto {
  id: string;
  eventId: string;
  eventTitle: string;
  email: string;
  fullName?: string;
  status: EventStaffStatus;
  invitedAt?: string;
  inviteExpiresAt?: string;
  acceptedAt?: string;
}

export type ScanInput = { qrPayload: string } | { ticketCode: string };

export function getCheckInEventsApi(): Promise<CheckInEventDto[]> {
  return fetchApi<CheckInEventDto[]>("/api/v1/check-in/events");
}

export function getCheckInEventApi(eventId: string): Promise<CheckInEventDto> {
  return fetchApi<CheckInEventDto>(`/api/v1/check-in/events/${encodeURIComponent(eventId)}`);
}

export function scanTicketApi(eventId: string, input: ScanInput): Promise<CheckInResultDto> {
  return fetchApi<CheckInResultDto>("/api/v1/check-in/scan", {
    method: "POST",
    body: JSON.stringify({ eventId, ...input }),
  });
}

export function undoCheckInApi(ticketId: string, eventId: string, reason: string): Promise<CheckInResultDto> {
  return fetchApi<CheckInResultDto>(`/api/v1/check-in/tickets/${encodeURIComponent(ticketId)}/undo`, {
    method: "POST",
    body: JSON.stringify({ eventId, reason }),
  });
}

export function acceptStaffInviteApi(token: string): Promise<EventStaffDto> {
  return fetchApi<EventStaffDto>("/api/v1/check-in/invites/accept", {
    method: "POST",
    body: JSON.stringify({ token }),
  });
}

export function listEventStaffApi(eventId: string): Promise<EventStaffDto[]> {
  return fetchApi<EventStaffDto[]>(`/api/v1/organizer/events/${encodeURIComponent(eventId)}/staff`);
}

export function inviteEventStaffApi(eventId: string, email: string): Promise<EventStaffDto> {
  return fetchApi<EventStaffDto>(`/api/v1/organizer/events/${encodeURIComponent(eventId)}/staff`, {
    method: "POST",
    body: JSON.stringify({ email }),
  });
}

export function revokeEventStaffApi(eventId: string, staffId: string): Promise<EventStaffDto> {
  return fetchApi<EventStaffDto>(
    `/api/v1/organizer/events/${encodeURIComponent(eventId)}/staff/${encodeURIComponent(staffId)}`,
    { method: "DELETE" }
  );
}
