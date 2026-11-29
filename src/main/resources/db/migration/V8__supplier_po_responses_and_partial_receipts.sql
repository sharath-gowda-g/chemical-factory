-- V8: suppliers answer purchase orders, and goods can arrive in several deliveries.
--
-- Purchase order life cycle (was APPROVED -> RECEIVED | CANCELLED):
--   SENT -> ACCEPTED -> SHIPPED -> PARTIALLY_RECEIVED -> RECEIVED
--   SENT -> REJECTED            (the supplier declines; the shortage is re-sourced elsewhere)
--   SENT | ACCEPTED -> CANCELLED (the factory withdraws the order before anything ships)

-- 1. New columns
ALTER TABLE purchase_orders ADD COLUMN source_sales_order_id bigint;
ALTER TABLE purchase_orders ADD COLUMN supplier_note        varchar(500);
ALTER TABLE purchase_orders ADD COLUMN rejection_reason     varchar(500);
ALTER TABLE purchase_orders ADD COLUMN accepted_at          timestamp;
ALTER TABLE purchase_orders ADD COLUMN rejected_at          timestamp;
ALTER TABLE purchase_orders ADD COLUMN shipped_at           timestamp;
ALTER TABLE purchase_orders ADD COLUMN shipment_reference   varchar(200);

COMMENT ON COLUMN purchase_orders.source_sales_order_id IS
    'Sales order whose shortage this automatic PO covers (null for manual POs). Used to re-source after a rejection.';

ALTER TABLE purchase_orders
    ADD CONSTRAINT fk_purchase_orders_source_sales_order
        FOREIGN KEY (source_sales_order_id) REFERENCES sales_orders (id) ON DELETE SET NULL;
CREATE INDEX idx_purchase_orders_source_sales_order ON purchase_orders (source_sales_order_id);

-- Automatic POs are numbered PO-AUTO-<salesOrderId>-<n>: link the existing ones to their order.
UPDATE purchase_orders po
SET source_sales_order_id = substring(po.po_number FROM '^PO-AUTO-([0-9]+)-')::bigint
WHERE po.po_number ~ '^PO-AUTO-[0-9]+-'
  AND EXISTS (SELECT 1 FROM sales_orders so
              WHERE so.id = substring(po.po_number FROM '^PO-AUTO-([0-9]+)-')::bigint);

-- 2. Statuses. Orders placed before suppliers could answer are treated as already accepted.
ALTER TABLE purchase_orders DROP CONSTRAINT IF EXISTS purchase_orders_status_check;

UPDATE purchase_orders po
SET status = CASE
                 WHEN EXISTS (SELECT 1 FROM purchase_order_lines l
                              WHERE l.purchase_order_id = po.id AND l.received_quantity > 0)
                     THEN 'PARTIALLY_RECEIVED'
                 ELSE 'ACCEPTED'
             END,
    accepted_at = COALESCE(po.created_at, now())
WHERE po.status = 'APPROVED';

ALTER TABLE purchase_orders ADD CONSTRAINT purchase_orders_status_check
    CHECK (status IN ('SENT', 'ACCEPTED', 'REJECTED', 'SHIPPED', 'PARTIALLY_RECEIVED', 'RECEIVED', 'CANCELLED'));

ALTER TABLE purchase_orders ADD CONSTRAINT purchase_orders_rejection_reason_check
    CHECK (status <> 'REJECTED' OR rejection_reason IS NOT NULL);

-- 3. Several lots per purchase order line (one per delivery).
CREATE INDEX IF NOT EXISTS idx_material_lots_purchase_order_line ON material_lots (purchase_order_line_id);
