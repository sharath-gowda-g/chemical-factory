-- V9: GST tax invoices for delivered sales orders, and customer payments against them.
--
-- Intra-state supply (customer in the factory's state): CGST + SGST, each half the GST rate.
-- Inter-state supply: IGST at the full rate. The factory's own GSTIN/state are configuration
-- (app.billing.*) and are copied onto every invoice, so old invoices never change.

-- 1. Tax data on master records
ALTER TABLE products ADD COLUMN hsn_code varchar(8);
ALTER TABLE products ADD COLUMN gst_rate numeric(5, 2) NOT NULL DEFAULT 18.00;
ALTER TABLE products ADD CONSTRAINT products_hsn_code_check CHECK (hsn_code IS NULL OR hsn_code ~ '^[0-9]{4,8}$');
ALTER TABLE products ADD CONSTRAINT products_gst_rate_check CHECK (gst_rate IN (0, 0.25, 3, 5, 12, 18, 28));

COMMENT ON COLUMN products.hsn_code IS 'Harmonized System of Nomenclature code printed on GST invoices';
COMMENT ON COLUMN products.gst_rate IS 'GST rate in percent (split into CGST+SGST or charged as IGST)';

-- HSN codes for the standard catalog (all chapter 28/29 chemicals are 18% GST).
UPDATE products SET hsn_code = '28061000' WHERE code = 'CHEM-HCL-37';
UPDATE products SET hsn_code = '28070010' WHERE code = 'CHEM-H2SO4-98';
UPDATE products SET hsn_code = '28151200' WHERE code = 'CHEM-NAOH-48';
UPDATE products SET hsn_code = '22072000' WHERE code = 'CHEM-ETHANOL-99';
UPDATE products SET hsn_code = '28080010' WHERE code = 'CHEM-HNO3-68';
UPDATE products SET hsn_code = '28289011' WHERE code = 'CHEM-NAOCL-12';
UPDATE products SET hsn_code = '29152100' WHERE code = 'CHEM-CH3COOH-99';
UPDATE products SET hsn_code = '28470000' WHERE code = 'CHEM-H2O2-50';

-- Customer's GST state (2-digit state code). Derived from the GSTIN when not set explicitly.
ALTER TABLE customers ADD COLUMN state_code varchar(2);
ALTER TABLE customers ADD CONSTRAINT customers_state_code_check CHECK (state_code IS NULL OR state_code ~ '^[0-9]{2}$');
UPDATE customers SET state_code = substring(gst_number FROM 1 FOR 2)
WHERE gst_number ~ '^(0[1-9]|[12][0-9]|3[0-8])';

-- 2. Invoices
CREATE SEQUENCE invoice_number_seq START WITH 1 INCREMENT BY 1;

CREATE TABLE invoices (
    id                        bigserial PRIMARY KEY,
    created_at                timestamp      NOT NULL DEFAULT now(),
    updated_at                timestamp,
    version                   bigint,
    invoice_number            varchar(30)    NOT NULL,
    sales_order_id            bigint         NOT NULL,
    customer_id               bigint         NOT NULL,
    invoice_date              date           NOT NULL,
    due_date                  date           NOT NULL,
    -- Seller (snapshot of configuration at issue time)
    seller_name               varchar(150)   NOT NULL,
    seller_gstin              varchar(15)    NOT NULL,
    seller_state_code         varchar(2)     NOT NULL,
    seller_address            varchar(500),
    -- Buyer (snapshot of the customer at issue time)
    buyer_name                varchar(150)   NOT NULL,
    buyer_gstin               varchar(50),
    buyer_address             varchar(500),
    place_of_supply           varchar(2)     NOT NULL,
    supply_type               varchar(20)    NOT NULL,
    -- Amounts
    taxable_amount            numeric(15, 2) NOT NULL,
    cgst_amount               numeric(15, 2) NOT NULL DEFAULT 0,
    sgst_amount               numeric(15, 2) NOT NULL DEFAULT 0,
    igst_amount               numeric(15, 2) NOT NULL DEFAULT 0,
    round_off                 numeric(15, 2) NOT NULL DEFAULT 0,
    grand_total               numeric(15, 2) NOT NULL,
    amount_paid               numeric(15, 2) NOT NULL DEFAULT 0,
    currency                  varchar(10)    NOT NULL DEFAULT 'INR',
    status                    varchar(20)    NOT NULL,
    cancellation_reason       varchar(500),
    CONSTRAINT uk_invoices_number UNIQUE (invoice_number),
    CONSTRAINT uk_invoices_sales_order UNIQUE (sales_order_id),
    CONSTRAINT fk_invoices_sales_order FOREIGN KEY (sales_order_id) REFERENCES sales_orders (id),
    CONSTRAINT fk_invoices_customer FOREIGN KEY (customer_id) REFERENCES customers (id),
    CONSTRAINT invoices_status_check CHECK (status IN ('ISSUED', 'PARTIALLY_PAID', 'PAID', 'CANCELLED')),
    CONSTRAINT invoices_supply_type_check CHECK (supply_type IN ('INTRA_STATE', 'INTER_STATE')),
    CONSTRAINT invoices_tax_split_check CHECK (
        (supply_type = 'INTRA_STATE' AND igst_amount = 0 AND cgst_amount = sgst_amount)
        OR (supply_type = 'INTER_STATE' AND cgst_amount = 0 AND sgst_amount = 0)),
    CONSTRAINT invoices_paid_check CHECK (amount_paid >= 0 AND amount_paid <= grand_total),
    CONSTRAINT invoices_due_check CHECK (due_date >= invoice_date)
);
CREATE INDEX idx_invoices_customer ON invoices (customer_id);
CREATE INDEX idx_invoices_status_due ON invoices (status, due_date);

CREATE TABLE invoice_lines (
    id                        bigserial PRIMARY KEY,
    created_at                timestamp      NOT NULL DEFAULT now(),
    updated_at                timestamp,
    version                   bigint,
    invoice_id                bigint         NOT NULL,
    line_number               int            NOT NULL,
    product_id                bigint         NOT NULL,
    description               varchar(200)   NOT NULL,
    hsn_code                  varchar(8),
    quantity                  numeric(15, 4) NOT NULL,
    unit                      varchar(30)    NOT NULL,
    unit_price                numeric(15, 4) NOT NULL,
    taxable_value             numeric(15, 2) NOT NULL,
    gst_rate                  numeric(5, 2)  NOT NULL,
    cgst_amount               numeric(15, 2) NOT NULL DEFAULT 0,
    sgst_amount               numeric(15, 2) NOT NULL DEFAULT 0,
    igst_amount               numeric(15, 2) NOT NULL DEFAULT 0,
    line_total                numeric(15, 2) NOT NULL,
    CONSTRAINT fk_invoice_lines_invoice FOREIGN KEY (invoice_id) REFERENCES invoices (id) ON DELETE CASCADE,
    CONSTRAINT fk_invoice_lines_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT uk_invoice_lines_number UNIQUE (invoice_id, line_number)
);

-- 3. Payments
CREATE TABLE payments (
    id                        bigserial PRIMARY KEY,
    created_at                timestamp      NOT NULL DEFAULT now(),
    updated_at                timestamp,
    version                   bigint,
    invoice_id                bigint         NOT NULL,
    payment_date              date           NOT NULL,
    amount                    numeric(15, 2) NOT NULL,
    method                    varchar(20)    NOT NULL,
    reference                 varchar(100),
    notes                     varchar(500),
    recorded_by               varchar(100),
    CONSTRAINT fk_payments_invoice FOREIGN KEY (invoice_id) REFERENCES invoices (id),
    CONSTRAINT payments_amount_check CHECK (amount > 0),
    CONSTRAINT payments_method_check CHECK (method IN ('BANK_TRANSFER', 'UPI', 'CHEQUE', 'CASH', 'CARD'))
);
CREATE INDEX idx_payments_invoice ON payments (invoice_id);
