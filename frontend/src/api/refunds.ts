import { fetchApi } from "./client";
import type { PageResponse } from "./events";

export type RefundPolicy = "NO_REFUND" | "FLEXIBLE" | "STANDARD";
export type RefundStatus = "REQUESTED" | "APPROVED" | "REJECTED" | "PROCESSING" | "SUCCEEDED" | "FAILED";
export type RefundReason = "NO_INVENTORY" | "EVENT_UNAVAILABLE" | "DUPLICATE_PAYMENT" | "CUSTOMER_REQUEST" | "EVENT_CANCELLED";
export type EventCancellationStatus = "REQUESTED" | "APPROVED" | "REJECTED" | "COMPLETED";

export interface RefundDto {
  id: string;
  bookingId: string;
  eventTitle?: string;
  customerEmail?: string;
  amount: number;
  bookingTotal?: number;
  reason: RefundReason;
  status: RefundStatus;
  note?: string;
  provider?: string;
  txnRef?: string;
  providerRef?: string;
  attempts: number;
  lastError?: string;
  nextAttemptAt?: string;
  decidedAt?: string;
  completedAt?: string;
  createdAt: string;
  updatedAt: string;
}

export interface RefundQuoteDto {
  bookingId: string;
  policy: RefundPolicy;
  eligible: boolean;
  percent: number;
  amount: number;
  bookingTotal: number;
  eventStartAt?: string;
  /** Lý do không hoàn được, khi eligible = false. */
  blockedReason?: string;
}

export interface EventCancellationDto {
  id: string;
  eventId: string;
  eventTitle: string;
  eventStartAt?: string;
  requestedByEmail?: string;
  reason: string;
  status: EventCancellationStatus;
  decisionNote?: string;
  decidedAt?: string;
  completedAt?: string;
  confirmedBookings: number;
  createdAt: string;
}

export interface AttemptRow {
  attemptId: string;
  bookingId: string;
  txnRef: string;
  provider: string;
  amount: number;
  status: string;
  bookingStatus: string;
  checkCount: number;
  lastCheckedAt?: string;
  note?: string;
  createdAt: string;
}

export interface ReconciliationReportDto {
  generatedAt: string;
  attemptsByStatus: Record<string, number>;
  refundsByStatus: Record<string, number>;
  outboxByStatus: Record<string, number>;
  unresolvedAttempts: AttemptRow[];
  flaggedAttempts: AttemptRow[];
  paidWithUnexpectedBooking: AttemptRow[];
  confirmedWithoutPayment: { bookingId: string; totalAmount: number; status: string; createdAt: string }[];
}

export interface ReconciliationRunDto {
  checked: number;
  confirmed: number;
  failed: number;
  stillPending: number;
  errors: number;
  mismatches: number;
}

const enc = encodeURIComponent;
const post = (body?: unknown) => ({ method: "POST", body: body === undefined ? undefined : JSON.stringify(body) });

// ---------- Khách ----------

export function getRefundQuoteApi(bookingId: string) {
  return fetchApi<RefundQuoteDto>(`/api/v1/bookings/${enc(bookingId)}/refund-quote`);
}

export function requestRefundApi(bookingId: string, note?: string) {
  return fetchApi<RefundDto>(`/api/v1/bookings/${enc(bookingId)}/refund-requests`, post({ note }));
}

export function getBookingRefundsApi(bookingId: string) {
  return fetchApi<RefundDto[]>(`/api/v1/bookings/${enc(bookingId)}/refunds`);
}

// ---------- Admin: hoàn tiền ----------

export function getAdminRefundsApi(statuses: RefundStatus[] = [], page = 0, size = 20) {
  const params = new URLSearchParams({ page: String(page), size: String(size) });
  statuses.forEach((s) => params.append("status", s));
  return fetchApi<PageResponse<RefundDto>>(`/api/v1/admin/refunds?${params}`);
}

export function approveRefundApi(id: string, note?: string) {
  return fetchApi<RefundDto>(`/api/v1/admin/refunds/${enc(id)}/approve`, post({ note }));
}

export function rejectRefundApi(id: string, note?: string) {
  return fetchApi<RefundDto>(`/api/v1/admin/refunds/${enc(id)}/reject`, post({ note }));
}

export function retryRefundApi(id: string) {
  return fetchApi<RefundDto>(`/api/v1/admin/refunds/${enc(id)}/retry`, post());
}

export function markRefundSucceededApi(id: string, providerRef: string, note?: string) {
  return fetchApi<RefundDto>(`/api/v1/admin/refunds/${enc(id)}/mark-succeeded`, post({ providerRef, note }));
}

// ---------- Admin: hủy sự kiện ----------

export function getAdminCancellationsApi(statuses: EventCancellationStatus[] = [], page = 0, size = 20) {
  const params = new URLSearchParams({ page: String(page), size: String(size) });
  statuses.forEach((s) => params.append("status", s));
  return fetchApi<PageResponse<EventCancellationDto>>(`/api/v1/admin/event-cancellations?${params}`);
}

export function approveCancellationApi(id: string, note?: string) {
  return fetchApi<EventCancellationDto>(`/api/v1/admin/event-cancellations/${enc(id)}/approve`, post({ note }));
}

export function rejectCancellationApi(id: string, note?: string) {
  return fetchApi<EventCancellationDto>(`/api/v1/admin/event-cancellations/${enc(id)}/reject`, post({ note }));
}

// ---------- Admin: đối soát ----------

export function getReconciliationReportApi() {
  return fetchApi<ReconciliationReportDto>("/api/v1/admin/reconciliation/report");
}

export function runReconciliationApi() {
  return fetchApi<ReconciliationRunDto>("/api/v1/admin/reconciliation/run", post());
}
