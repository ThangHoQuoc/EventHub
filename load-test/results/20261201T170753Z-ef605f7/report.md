# Kết quả đo mở bán vé 20261201T170753Z

| Hạng mục | Giá trị |
|---|---|
| Commit | `ef605f727c0c46fd78f2f772e35178422e3bfc27` |
| Khách tranh mua cùng lúc | 300 (mỗi khách 1 đơn, 1 vé/đơn) |
| Số vé | 100 |
| Đặt thành công | 100 |
| Từ chối đúng nghiệp vụ (hết vé) | 200 |
| Từ chối nghiệp vụ khác | 0 |
| Lỗi kỹ thuật (5xx/timeout) | 0 |
| Độ trễ tạo đơn p50 / p95 / p99 (ms) | 582 / 1267 / 1476 |
| **Bán vượt theo DB** (`reconcile.sql`) | **0** |
| Lệch sold_quantity so với booking_items | 0 |
| Đối chiếu DB đạt | true |
| k6 exit code (ngưỡng) | 0 |

Môi trường: xem `environment.txt`. Số liệu thô: `k6-summary.json`, `reconcile.json`.
