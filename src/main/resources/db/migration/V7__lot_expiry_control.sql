-- V7: shelf-life control. Lots past their expiry date are marked EXPIRED (by a daily job) and are
-- never dispatched; the move is recorded in the stock ledger.

ALTER TABLE material_lots DROP CONSTRAINT IF EXISTS material_lots_status_check;
ALTER TABLE material_lots ADD CONSTRAINT material_lots_status_check
    CHECK (status IN ('QUARANTINE', 'RELEASED', 'REJECTED', 'CONSUMED', 'EXPIRED'));

ALTER TABLE stock_movements DROP CONSTRAINT IF EXISTS stock_movements_type_check;
ALTER TABLE stock_movements ADD CONSTRAINT stock_movements_type_check
    CHECK (movement_type IN ('OPENING_BALANCE', 'RECEIVED', 'RELEASED', 'REJECTED', 'CONSUMED', 'EXPIRED'));

ALTER TABLE material_lots DROP CONSTRAINT IF EXISTS material_lots_expiry_after_manufacturing_check;
ALTER TABLE material_lots ADD CONSTRAINT material_lots_expiry_after_manufacturing_check
    CHECK (expiry_date IS NULL OR manufacturing_date IS NULL OR expiry_date > manufacturing_date);

-- Finding lots that have expired or will soon (status filter first, then date).
CREATE INDEX IF NOT EXISTS idx_material_lots_status_expiry ON material_lots (status, expiry_date)
    WHERE expiry_date IS NOT NULL;
