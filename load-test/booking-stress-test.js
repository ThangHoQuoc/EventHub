/**
 * EventHub: kịch bản "mở bán vé" (flash sale) cho k6, tái lập được (mục 5.1).
 *
 * setup():
 *   1. Đăng nhập organizer (ORGANIZER_EMAIL / ORGANIZER_PASSWORD, tài khoản đã có role ORGANIZER).
 *   2. Tạo sự kiện mới + một loại vé STOCK chỗ, rồi xuất bản. ID lấy từ phản hồi, không cố định trong script.
 *   3. Đăng ký và đăng nhập CUSTOMERS khách riêng biệt; mỗi VU dùng token của một khách.
 *
 * Mỗi VU gửi đúng một yêu cầu đặt QTY vé cùng lúc (per-vu-iterations), nên số yêu cầu > số vé.
 * Kết quả được phân loại theo mã lỗi nghiệp vụ trong body (`code`), không theo HTTP status.
 *
 * Script KHÔNG kết luận về bán vượt: số liệu oversell lấy từ truy vấn DB `reconcile.sql` sau khi chạy.
 * Dùng `run-load-test.sh` để chạy trọn bộ và lưu kết quả vào `load-test/results/`.
 */
import http from 'k6/http';
import { check } from 'k6';
import { Counter, Trend } from 'k6/metrics';
import exec from 'k6/execution';

const BASE_URL = __ENV.API_URL || 'http://localhost:8080';
const CUSTOMERS = Number(__ENV.CUSTOMERS || 300);
const STOCK = Number(__ENV.STOCK || 100);
const QTY = Number(__ENV.QTY || 1);
const RUN_ID = __ENV.RUN_ID || `${Date.now()}`;
// Mật khẩu chỉ dùng cho tài khoản thử sinh trong lần chạy này; không ghi vào kết quả.
const CUSTOMER_PASSWORD = __ENV.CUSTOMER_PASSWORD || `lt-${RUN_ID}-pw`;

export const bookingOk = new Counter('booking_ok');
export const rejectedNotEnough = new Counter('booking_rejected_not_enough_tickets');
export const rejectedOtherBusiness = new Counter('booking_rejected_other_business');
export const technicalErrors = new Counter('booking_technical_errors');
export const bookingLatency = new Trend('booking_latency', true);

export const options = {
  setupTimeout: '10m',
  scenarios: {
    flash_sale: {
      executor: 'per-vu-iterations',
      vus: CUSTOMERS,
      iterations: 1,
      maxDuration: '2m',
    },
  },
  // Mục tiêu thử nghiệm, không phải SLA đã chứng minh.
  thresholds: {
    booking_technical_errors: ['count==0'],
    'http_req_duration{name:create_booking}': ['p(95)<2000'],
  },
  summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

const json = { 'Content-Type': 'application/json' };
const auth = (token) => ({ ...json, Authorization: `Bearer ${token}` });

function body(res) {
  try {
    return res.json();
  } catch (_) {
    return {};
  }
}

function must(res, label) {
  const b = body(res);
  if (res.status >= 300 || (b.code !== undefined && b.code !== 1000)) {
    throw new Error(`${label} thất bại: HTTP ${res.status} code=${b.code} ${b.message || ''}`);
  }
  return b.result;
}

function login(email, password) {
  const res = http.post(`${BASE_URL}/api/v1/auth/login`, JSON.stringify({ email, password }), { headers: json });
  return must(res, `login ${email}`).accessToken;
}

export function setup() {
  const organizerToken = login(__ENV.ORGANIZER_EMAIL, __ENV.ORGANIZER_PASSWORD);

  const start = new Date(Date.now() + 7 * 24 * 3600 * 1000);
  const end = new Date(start.getTime() + 4 * 3600 * 1000);
  const event = must(
    http.post(
      `${BASE_URL}/api/v1/events`,
      JSON.stringify({
        title: `Load test ${RUN_ID}`,
        description: 'Sự kiện sinh tự động cho bài đo tải; xóa được sau khi chạy.',
        location: 'Load test',
        category: 'Load test',
        startAt: start.toISOString(),
        endAt: end.toISOString(),
        maxTicketsPerCustomer: Math.max(QTY, 1),
      }),
      { headers: auth(organizerToken) }
    ),
    'create event'
  );
  const ticketType = must(
    http.post(
      `${BASE_URL}/api/v1/events/${event.id}/ticket-types`,
      JSON.stringify({ name: 'Standard', price: 100000, quantity: STOCK }),
      { headers: auth(organizerToken) }
    ),
    'create ticket type'
  );
  must(http.post(`${BASE_URL}/api/v1/events/${event.id}/publish`, null, { headers: auth(organizerToken) }), 'publish');

  // Đăng ký + đăng nhập theo lô để setup không quá lâu.
  const tokens = [];
  const batchSize = 25;
  for (let offset = 0; offset < CUSTOMERS; offset += batchSize) {
    const emails = [];
    for (let i = offset; i < Math.min(offset + batchSize, CUSTOMERS); i++) emails.push(`lt-${RUN_ID}-${i}@loadtest.invalid`);
    http.batch(
      emails.map((email) => [
        'POST',
        `${BASE_URL}/api/v1/auth/register`,
        JSON.stringify({ email, password: CUSTOMER_PASSWORD, fullName: 'Load test customer' }),
        { headers: json },
      ])
    ).forEach((res, i) => must(res, `register ${emails[i]}`));
    http.batch(
      emails.map((email) => [
        'POST',
        `${BASE_URL}/api/v1/auth/login`,
        JSON.stringify({ email, password: CUSTOMER_PASSWORD }),
        { headers: json },
      ])
    ).forEach((res, i) => tokens.push(must(res, `login ${emails[i]}`).accessToken));
  }

  console.log(`EVENT_ID=${event.id} TICKET_TYPE_ID=${ticketType.id} STOCK=${STOCK} CUSTOMERS=${CUSTOMERS}`);
  return { eventId: event.id, ticketTypeId: ticketType.id, tokens };
}

export default function (data) {
  const token = data.tokens[exec.vu.idInTest - 1];
  const res = http.post(
    `${BASE_URL}/api/v1/bookings`,
    JSON.stringify({ items: [{ ticketTypeId: data.ticketTypeId, quantity: QTY }] }),
    { headers: auth(token), tags: { name: 'create_booking' } }
  );
  bookingLatency.add(res.timings.duration);
  const code = body(res).code;

  if (res.status >= 500 || res.status === 0) {
    technicalErrors.add(1);
  } else if (res.status < 300 && code === 1000) {
    bookingOk.add(1);
  } else if (code === 1036 || code === 1035) {
    // Hết vé / phần còn lại dành cho hàng chờ: từ chối đúng nghiệp vụ.
    rejectedNotEnough.add(1);
  } else {
    rejectedOtherBusiness.add(1);
    console.warn(`Từ chối khác: HTTP ${res.status} code=${code}`);
  }

  check(res, { 'không có lỗi kỹ thuật (5xx/timeout)': (r) => r.status > 0 && r.status < 500 });

  // Đọc chi tiết sự kiện sau khi mua, có token (endpoint yêu cầu xác thực).
  const read = http.get(`${BASE_URL}/api/v1/events/${data.eventId}/ticket-types`, {
    headers: auth(token),
    tags: { name: 'list_ticket_types' },
  });
  check(read, { 'đọc loại vé 200': (r) => r.status === 200 });
}

export function teardown(data) {
  console.log(`EVENT_ID=${data.eventId} TICKET_TYPE_ID=${data.ticketTypeId}`);
}
