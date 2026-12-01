#!/usr/bin/env bash
# Chạy trọn bài đo mở bán vé và lưu bằng chứng vào load-test/results/<thời điểm>-<commit>/ (mục 5.1).
#
# CHỈ chạy trên môi trường thử có thể bỏ dữ liệu: script tạo tài khoản, sự kiện và đơn thật,
# và nâng một tài khoản thử lên ORGANIZER bằng SQL.
#
# Biến môi trường:
#   API_URL        URL backend (mặc định http://localhost:8080)
#   DATABASE_URL   chuỗi kết nối psql tới đúng DB backend đang dùng (bắt buộc, để đối chiếu)
#   CUSTOMERS      số khách tranh mua cùng lúc (mặc định 300)
#   STOCK          số vé của loại vé (mặc định 100)
#   QTY            số vé mỗi đơn (mặc định 1)
#   K6             đường dẫn k6 (mặc định k6 trong PATH)
#   BACKEND_PROFILE, HIKARI_MAX_POOL_SIZE  ghi lại cấu hình backend vào environment.txt
#   NOTES          ghi chú môi trường (ví dụ "laptop, backend + Postgres cùng máy")
set -euo pipefail

API_URL=${API_URL:-http://localhost:8080}
CUSTOMERS=${CUSTOMERS:-300}
STOCK=${STOCK:-100}
QTY=${QTY:-1}
K6=${K6:-k6}
: "${DATABASE_URL:?Cần DATABASE_URL (psql) của DB thử để đối chiếu tồn kho}"

ROOT=$(cd "$(dirname "$0")/.." && pwd)
COMMIT=$(git -C "$ROOT" rev-parse HEAD)
RUN_ID=$(date -u +%Y%m%dT%H%M%SZ)
OUT="$ROOT/load-test/results/${RUN_ID}-${COMMIT:0:7}"
mkdir -p "$OUT"

# Tài khoản organizer thử cho lần chạy này. Mật khẩu sinh ngẫu nhiên, không ghi ra kết quả.
ORG_EMAIL="lt-${RUN_ID,,}-organizer@loadtest.invalid"
ORG_PASSWORD="lt-$(od -An -N12 -tx1 /dev/urandom | tr -d ' \n')"
curl -fsS -X POST "$API_URL/api/v1/auth/register" -H 'Content-Type: application/json' \
  -d "{\"email\":\"$ORG_EMAIL\",\"password\":\"$ORG_PASSWORD\",\"fullName\":\"Load test organizer\"}" > /dev/null
psql "$DATABASE_URL" -q -v ON_ERROR_STOP=1 -c "UPDATE users SET role = 'ORGANIZER' WHERE email = '$ORG_EMAIL'"

{
  echo "run_id: $RUN_ID"
  echo "commit: $COMMIT"
  echo "api_url: $API_URL"
  echo "customers: $CUSTOMERS"
  echo "stock: $STOCK"
  echo "qty_per_booking: $QTY"
  echo "k6: $("$K6" version | head -1)"
  echo "os: $(uname -srm)"
  echo "cpu: $(grep -m1 'model name' /proc/cpuinfo 2>/dev/null | cut -d: -f2 | xargs) x $(nproc)"
  echo "memory: $(free -h 2>/dev/null | awk '/Mem:/ {print $2}')"
  echo "postgres: $(psql "$DATABASE_URL" -At -c 'show server_version')"
  echo "java: $(java -version 2>&1 | grep -m1 version)"
  echo "backend_profile: ${BACKEND_PROFILE:-không ghi}"
  echo "hikari_max_pool_size: ${HIKARI_MAX_POOL_SIZE:-10 (mặc định)}"
  echo "notes: ${NOTES:-}"
} > "$OUT/environment.txt"

set +e
CUSTOMER_PASSWORD="lt-$(od -An -N12 -tx1 /dev/urandom | tr -d ' \n')" \
ORGANIZER_EMAIL="$ORG_EMAIL" ORGANIZER_PASSWORD="$ORG_PASSWORD" \
API_URL="$API_URL" CUSTOMERS="$CUSTOMERS" STOCK="$STOCK" QTY="$QTY" RUN_ID="${RUN_ID,,}" \
  "$K6" run --quiet --summary-export="$OUT/k6-summary.json" "$ROOT/load-test/booking-stress-test.js" \
  > "$OUT/k6-output.txt" 2>&1
K6_EXIT=$?
set -e
# setup_data chứa token đăng nhập của các khách thử: không lưu vào kết quả.
if [ -f "$OUT/k6-summary.json" ]; then
  jq 'del(.setup_data)' "$OUT/k6-summary.json" > "$OUT/k6-summary.json.tmp" && mv "$OUT/k6-summary.json.tmp" "$OUT/k6-summary.json"
fi

EVENT_ID=$(grep -o 'EVENT_ID=[^ "]*' "$OUT/k6-output.txt" | head -1 | cut -d= -f2)
if [ -z "$EVENT_ID" ]; then
  echo "k6 không tạo được sự kiện thử; xem $OUT/k6-output.txt" >&2
  exit 1
fi
psql "$DATABASE_URL" -At -v event_id="'$EVENT_ID'" -f "$ROOT/load-test/reconcile.sql" | jq . > "$OUT/reconcile.json"

metric() { jq -r "$1 // 0" "$OUT/k6-summary.json"; }
OK=$(jq -r .ok "$OUT/reconcile.json")
cat > "$OUT/report.md" <<EOF
# Kết quả đo mở bán vé $RUN_ID

| Hạng mục | Giá trị |
|---|---|
| Commit | \`$COMMIT\` |
| Khách tranh mua cùng lúc | $CUSTOMERS (mỗi khách 1 đơn, $QTY vé/đơn) |
| Số vé | $STOCK |
| Đặt thành công | $(metric '.metrics.booking_ok.count') |
| Từ chối đúng nghiệp vụ (hết vé) | $(metric '.metrics.booking_rejected_not_enough_tickets.count') |
| Từ chối nghiệp vụ khác | $(metric '.metrics.booking_rejected_other_business.count') |
| Lỗi kỹ thuật (5xx/timeout) | $(metric '.metrics.booking_technical_errors.count') |
| Độ trễ tạo đơn p50 / p95 / p99 (ms) | $(metric '.metrics.booking_latency.med' | xargs printf '%.0f') / $(metric '.metrics.booking_latency["p(95)"]' | xargs printf '%.0f') / $(metric '.metrics.booking_latency["p(99)"]' | xargs printf '%.0f') |
| **Bán vượt theo DB** (\`reconcile.sql\`) | **$(jq -r .total_oversold "$OUT/reconcile.json")** |
| Lệch sold_quantity so với booking_items | $(jq -r .total_drift "$OUT/reconcile.json") |
| Đối chiếu DB đạt | $OK |
| k6 exit code (ngưỡng) | $K6_EXIT |

Môi trường: xem \`environment.txt\`. Số liệu thô: \`k6-summary.json\`, \`reconcile.json\`.
EOF
cat "$OUT/report.md"
[ "$OK" = "true" ] || { echo "ĐỐI CHIẾU DB THẤT BẠI" >&2; exit 2; }
