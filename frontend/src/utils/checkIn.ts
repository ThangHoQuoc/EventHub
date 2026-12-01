import type { CheckInResultCode, ScanInput } from "../api/checkin";

export type CheckInTone = "success" | "warning" | "danger";

export interface CheckInView {
  tone: CheckInTone;
  title: string;
  /** Có cho khách qua cổng không. */
  admit: boolean;
}

const VIEWS: Record<CheckInResultCode, CheckInView> = {
  OK: { tone: "success", title: "HỢP LỆ · MỜI VÀO", admit: true },
  ALREADY_USED: { tone: "danger", title: "VÉ ĐÃ ĐƯỢC SỬ DỤNG", admit: false },
  WRONG_EVENT: { tone: "warning", title: "SAI SỰ KIỆN", admit: false },
  CANCELLED: { tone: "danger", title: "VÉ ĐÃ HỦY", admit: false },
  NOT_FOUND: { tone: "danger", title: "KHÔNG TÌM THẤY VÉ", admit: false },
  INVALID_QR: { tone: "danger", title: "QR KHÔNG HỢP LỆ", admit: false },
  TOO_EARLY: { tone: "warning", title: "CHƯA MỞ CỔNG", admit: false },
  EVENT_CLOSED: { tone: "warning", title: "SỰ KIỆN KHÔNG MỞ CHECK-IN", admit: false },
  UNDONE: { tone: "warning", title: "ĐÃ HOÀN TÁC CHECK-IN", admit: false },
};

export function checkInView(result: CheckInResultCode): CheckInView {
  return VIEWS[result] ?? { tone: "danger", title: "KHÔNG XÁC ĐỊNH", admit: false };
}

/**
 * QR đã ký có dạng ticketId.eventId.version.mac (đúng 3 dấu chấm, không khoảng trắng);
 * mọi chuỗi khác coi như mã vé gõ tay.
 */
export function classifyScanInput(raw: string): ScanInput | null {
  const value = raw.trim();
  if (!value) return null;
  const parts = value.split(".");
  if (parts.length === 4 && !/\s/.test(value) && parts.every((part) => part.length > 0)) {
    return { qrPayload: value };
  }
  return { ticketCode: value };
}

/** "ABCDEFGHJK..." -> "ABCD-EFGH-JK..." để đọc/đọc to dễ hơn; backend bỏ qua dấu gạch. */
export function formatTicketCode(code: string | undefined | null, groupSize = 4): string {
  if (!code) return "";
  const clean = code.replace(/[^0-9a-z]/gi, "").toUpperCase();
  const groups: string[] = [];
  for (let index = 0; index < clean.length; index += groupSize) {
    groups.push(clean.slice(index, index + groupSize));
  }
  return groups.join("-");
}

/** 10 ký tự đầu: đủ để soát vé gõ tay trong phạm vi một sự kiện. */
export function shortTicketCode(code: string | undefined | null): string {
  if (!code) return "";
  return formatTicketCode(code.replace(/[^0-9a-z]/gi, "").toUpperCase().slice(0, 10), 5);
}

export function canUndo(undoableUntil: string | undefined, now: number = Date.now()): boolean {
  if (!undoableUntil) return false;
  const deadline = Date.parse(undoableUntil);
  return Number.isFinite(deadline) && deadline > now;
}

export function checkInProgress(checkedIn: number, issued: number): number {
  if (!issued || issued <= 0) return 0;
  return Math.min(100, Math.round((checkedIn / issued) * 100));
}
