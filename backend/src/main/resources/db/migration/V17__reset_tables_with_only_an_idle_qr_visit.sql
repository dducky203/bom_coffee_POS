-- Keep the existing QR session and order. Restore the table's empty status only
-- when its only open order was created by a public scan and has no activity.
UPDATE restaurant_tables t
SET status = 'EMPTY'
WHERE t.status = 'SERVING'
  AND t.type = 'DRINK'
  AND t.name <> 'Mang về'
  AND EXISTS (
      SELECT 1
      FROM table_sessions s
      JOIN orders o ON o.id = s.order_id AND o.table_id = s.table_id
      WHERE s.table_id = t.id
        AND s.status = 'ACTIVE'
        AND s.opened_by IS NULL
        AND o.status = 'OPEN'
        AND o.staff_id IS NULL
        AND o.customer_name IS NULL
        AND o.final_amount = 0
        AND NOT EXISTS (SELECT 1 FROM orders other_order
                        WHERE other_order.table_id = t.id AND other_order.id <> o.id AND other_order.status = 'OPEN')
        AND NOT EXISTS (SELECT 1 FROM qr_order_requests r WHERE r.session_id = s.id OR r.order_id = o.id)
        AND NOT EXISTS (SELECT 1 FROM order_items i WHERE i.order_id = o.id)
        AND NOT EXISTS (SELECT 1 FROM billiard_sessions b WHERE b.order_id = o.id)
        AND NOT EXISTS (SELECT 1 FROM payments p WHERE p.order_id = o.id)
  );
