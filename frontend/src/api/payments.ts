import { fetchApi } from "./client";

export interface ConfirmPaymentPayload {
  bookingId: string;
  provider: string;
  providerTransactionId: string;
  /** Số tiền thực nhận; backend từ chối nếu khác tổng đơn. */
  amount: number;
  /** Lý do xác nhận tay; ghi vào audit log. */
  reason: string;
}

export interface CreatePaymentUrlPayload {
  bookingId: string;
  bankCode?: string;
}

export interface PaymentUrlDto {
  paymentUrl: string;
  bookingId: string;
  provider: string;
  /** Mã giao dịch riêng của lần thanh toán này (không còn là bookingId). */
  txnRef: string;
  expiresAt: string;
}

export type PaymentAttemptStatus =
  | "PENDING"
  | "SUCCESS"
  | "SUCCESS_LATE"
  | "REFUND_REQUIRED"
  | "FAILED"
  | "EXPIRED";

/** Kết quả trả về từ return URL của VNPay. */
export interface PaymentResultDto {
  bookingId: string;
  txnRef: string;
  attemptStatus: PaymentAttemptStatus;
  bookingStatus: string;
  /** Tiền đã về nhưng không giao được vé; EventHub đã tạo yêu cầu hoàn tiền. */
  refundRequired: boolean;
}

export interface PaymentDto {
  id: string;
  bookingId: string;
  amount: number;
  status: "PENDING" | "SUCCESS" | "FAILED";
  provider: string;
  providerTransactionId: string;
  paidAt: string;
  bookingStatus: string;
}

export async function confirmPaymentApi(payload: ConfirmPaymentPayload): Promise<PaymentDto> {
  return fetchApi<PaymentDto>("/api/v1/payments/confirm", {
    method: "POST",
    body: JSON.stringify(payload),
  });
}

export async function createPaymentUrlApi(payload: CreatePaymentUrlPayload): Promise<PaymentUrlDto> {
  return fetchApi<PaymentUrlDto>("/api/v1/payments/create-url", {
    method: "POST",
    body: JSON.stringify(payload),
  });
}

export async function vnpayCallbackApi(queryString: string): Promise<PaymentResultDto> {
  const cleanQuery = queryString.startsWith("?") ? queryString.substring(1) : queryString;
  return fetchApi<PaymentResultDto>(`/api/v1/payments/vnpay-callback?${cleanQuery}`, {
    method: "GET",
  });
}
