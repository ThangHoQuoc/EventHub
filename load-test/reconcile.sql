-- Đối chiếu tồn kho sau bài đo tải (mục 5.1). Chạy:
--   psql "$DATABASE_URL" -v event_id="'<EVENT_ID>'" -At -f load-test/reconcile.sql
-- Kết quả là một dòng JSON. Bán vượt (oversold) chứng minh bằng dữ liệu DB, không bằng đếm lỗi 5xx:
--   oversold  = số vé đang giữ hoặc đã trả tiền vượt quá quantity của loại vé (phải = 0)
--   drift     = sold_quantity trên ticket_types lệch với tổng booking_items đang giữ/đã trả (phải = 0)
WITH per_type AS (
    SELECT tt.id,
           tt.name,
           tt.quantity,
           tt.sold_quantity,
           tt.offered_quantity,
           COALESCE(SUM(bi.quantity) FILTER (WHERE b.status IN ('PENDING_PAYMENT', 'CONFIRMED')), 0) AS held_or_paid,
           COUNT(DISTINCT b.id) FILTER (WHERE b.status IN ('PENDING_PAYMENT', 'CONFIRMED')) AS active_bookings,
           COUNT(DISTINCT b.customer_id) FILTER (WHERE b.status IN ('PENDING_PAYMENT', 'CONFIRMED')) AS distinct_customers
    FROM ticket_types tt
    LEFT JOIN booking_items bi ON bi.ticket_type_id = tt.id
    LEFT JOIN bookings b ON b.id = bi.booking_id
    WHERE tt.event_id = :event_id
    GROUP BY tt.id, tt.name, tt.quantity, tt.sold_quantity, tt.offered_quantity
)
SELECT json_build_object(
    'event_id', :event_id,
    'checked_at', now(),
    'ticket_types', json_agg(json_build_object(
        'id', id,
        'name', name,
        'quantity', quantity,
        'sold_quantity', sold_quantity,
        'offered_quantity', offered_quantity,
        'held_or_paid_in_bookings', held_or_paid,
        'active_bookings', active_bookings,
        'distinct_customers', distinct_customers,
        'oversold', GREATEST(held_or_paid - quantity, 0),
        'drift', sold_quantity - held_or_paid
    )),
    'total_oversold', SUM(GREATEST(held_or_paid - quantity, 0)),
    'total_drift', SUM(ABS(sold_quantity - held_or_paid)),
    'ok', SUM(GREATEST(held_or_paid - quantity, 0)) = 0 AND SUM(ABS(sold_quantity - held_or_paid)) = 0
)
FROM per_type;
