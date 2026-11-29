-- V2: indexes for the application's query patterns.
-- PostgreSQL does not index foreign keys automatically; without these, joins, FIFO lookups and
-- stock aggregation degrade to full table scans as data grows.
-- IF NOT EXISTS keeps this safe for databases baselined from an existing schema.

-- Inventory: FIFO lot selection and stock aggregation (product + status, oldest first).
CREATE INDEX IF NOT EXISTS idx_material_lots_product_status_created
    ON material_lots (product_id, status, created_at, id);
CREATE INDEX IF NOT EXISTS idx_material_lots_purchase_order
    ON material_lots (purchase_order_id);

-- Sales orders: joins and status filtering.
CREATE INDEX IF NOT EXISTS idx_sales_orders_customer ON sales_orders (customer_id);
CREATE INDEX IF NOT EXISTS idx_sales_orders_product ON sales_orders (product_id);
CREATE INDEX IF NOT EXISTS idx_sales_orders_status ON sales_orders (status);

-- Procurement.
CREATE INDEX IF NOT EXISTS idx_purchase_orders_supplier ON purchase_orders (supplier_id);
CREATE INDEX IF NOT EXISTS idx_purchase_orders_product ON purchase_orders (product_id);
CREATE INDEX IF NOT EXISTS idx_material_requirements_sales_order_product
    ON material_requirements (sales_order_id, product_id);
CREATE INDEX IF NOT EXISTS idx_material_requirements_product ON material_requirements (product_id);

-- Quality control.
CREATE INDEX IF NOT EXISTS idx_quality_inspections_lot ON quality_inspections (material_lot_id);

-- Customer matching in the self-service portal (GSTIN, then case-insensitive email).
CREATE INDEX IF NOT EXISTS idx_customers_gst_number ON customers (gst_number);
CREATE INDEX IF NOT EXISTS idx_customers_email_upper ON customers (upper(email));

-- Authentication lookups are case-insensitive on email.
CREATE INDEX IF NOT EXISTS idx_users_email_upper ON users (upper(email));
CREATE INDEX IF NOT EXISTS idx_otp_verifications_email_type
    ON otp_verifications (upper(email), otp_type, created_at);
