-- V10: recipes (bills of materials) and production batches.
--
-- A FINISHED chemical is made from RAW_MATERIAL chemicals by a recipe. A production batch is
-- planned from the recipe (its quantities are copied onto the batch), started (raw material lots
-- are issued, earliest expiry first) and completed (the output becomes a new QUARANTINE lot that
-- goes through QC like a purchased lot).

-- 1. Product type
ALTER TABLE products ADD COLUMN product_type varchar(20) NOT NULL DEFAULT 'BOTH';
ALTER TABLE products ADD CONSTRAINT products_type_check CHECK (product_type IN ('RAW_MATERIAL', 'FINISHED', 'BOTH'));
COMMENT ON COLUMN products.product_type IS
    'RAW_MATERIAL: bought, used in recipes, not sold. FINISHED: made and sold, not bought. BOTH: either.';

-- 2. Recipes
CREATE TABLE recipes (
    id              bigserial PRIMARY KEY,
    created_at      timestamp      NOT NULL DEFAULT now(),
    updated_at      timestamp,
    version         bigint,
    product_id      bigint         NOT NULL,
    output_quantity numeric(15, 4) NOT NULL,
    notes           varchar(500),
    CONSTRAINT uk_recipes_product UNIQUE (product_id),
    CONSTRAINT fk_recipes_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT recipes_output_check CHECK (output_quantity > 0)
);

CREATE TABLE recipe_lines (
    id                   bigserial PRIMARY KEY,
    created_at           timestamp      NOT NULL DEFAULT now(),
    updated_at           timestamp,
    version              bigint,
    recipe_id            bigint         NOT NULL,
    line_number          int            NOT NULL,
    component_product_id bigint         NOT NULL,
    quantity             numeric(15, 4) NOT NULL,
    CONSTRAINT fk_recipe_lines_recipe FOREIGN KEY (recipe_id) REFERENCES recipes (id) ON DELETE CASCADE,
    CONSTRAINT fk_recipe_lines_component FOREIGN KEY (component_product_id) REFERENCES products (id),
    CONSTRAINT uk_recipe_lines_component UNIQUE (recipe_id, component_product_id),
    CONSTRAINT recipe_lines_quantity_check CHECK (quantity > 0)
);

-- 3. Production batches
CREATE SEQUENCE production_batch_number_seq START WITH 1 INCREMENT BY 1;

CREATE TABLE production_batches (
    id                    bigserial PRIMARY KEY,
    created_at            timestamp      NOT NULL DEFAULT now(),
    updated_at            timestamp,
    version               bigint,
    batch_number          varchar(30)    NOT NULL,
    product_id            bigint         NOT NULL,
    planned_quantity      numeric(15, 4) NOT NULL,
    actual_quantity       numeric(15, 4),
    status                varchar(20)    NOT NULL,
    planned_date          date           NOT NULL,
    source_sales_order_id bigint,
    started_at            timestamp,
    completed_at          timestamp,
    material_cost         numeric(15, 2),
    conversion_cost       numeric(15, 2),
    unit_cost             numeric(15, 4),
    yield_percent         numeric(7, 2),
    waste_quantity        numeric(15, 4),
    output_lot_id         bigint,
    notes                 varchar(500),
    cancellation_reason   varchar(500),
    CONSTRAINT uk_production_batches_number UNIQUE (batch_number),
    CONSTRAINT fk_production_batches_product FOREIGN KEY (product_id) REFERENCES products (id),
    CONSTRAINT fk_production_batches_sales_order FOREIGN KEY (source_sales_order_id) REFERENCES sales_orders (id) ON DELETE SET NULL,
    CONSTRAINT fk_production_batches_output_lot FOREIGN KEY (output_lot_id) REFERENCES material_lots (id),
    CONSTRAINT production_batches_status_check CHECK (status IN ('PLANNED', 'IN_PROGRESS', 'COMPLETED', 'FAILED', 'CANCELLED')),
    CONSTRAINT production_batches_quantity_check CHECK (planned_quantity > 0 AND (actual_quantity IS NULL OR actual_quantity >= 0))
);
CREATE INDEX idx_production_batches_product_status ON production_batches (product_id, status);

-- Raw materials a batch needs (recipe scaled to the batch, copied when planned).
CREATE TABLE production_batch_components (
    id                   bigserial PRIMARY KEY,
    created_at           timestamp      NOT NULL DEFAULT now(),
    updated_at           timestamp,
    version              bigint,
    production_batch_id  bigint         NOT NULL,
    line_number          int            NOT NULL,
    component_product_id bigint         NOT NULL,
    required_quantity    numeric(15, 4) NOT NULL,
    issued_quantity      numeric(15, 4) NOT NULL DEFAULT 0,
    CONSTRAINT fk_batch_components_batch FOREIGN KEY (production_batch_id) REFERENCES production_batches (id) ON DELETE CASCADE,
    CONSTRAINT fk_batch_components_product FOREIGN KEY (component_product_id) REFERENCES products (id),
    CONSTRAINT uk_batch_components UNIQUE (production_batch_id, component_product_id),
    CONSTRAINT batch_components_quantity_check CHECK (required_quantity > 0 AND issued_quantity >= 0)
);
CREATE INDEX idx_batch_components_product ON production_batch_components (component_product_id);

-- Exactly which raw material lots went into a batch (traceability).
CREATE TABLE production_lot_issues (
    id                  bigserial PRIMARY KEY,
    created_at          timestamp      NOT NULL DEFAULT now(),
    updated_at          timestamp,
    version             bigint,
    production_batch_id bigint         NOT NULL,
    material_lot_id     bigint         NOT NULL,
    quantity            numeric(15, 4) NOT NULL,
    unit_cost           numeric(15, 4) NOT NULL,
    CONSTRAINT fk_lot_issues_batch FOREIGN KEY (production_batch_id) REFERENCES production_batches (id) ON DELETE CASCADE,
    CONSTRAINT fk_lot_issues_lot FOREIGN KEY (material_lot_id) REFERENCES material_lots (id),
    CONSTRAINT lot_issues_quantity_check CHECK (quantity > 0)
);
CREATE INDEX idx_lot_issues_lot ON production_lot_issues (material_lot_id);

-- 4. Lots made in the factory point to their batch; a new ledger movement type for them.
ALTER TABLE material_lots ADD COLUMN production_batch_id bigint;
ALTER TABLE material_lots ADD CONSTRAINT fk_material_lots_production_batch
    FOREIGN KEY (production_batch_id) REFERENCES production_batches (id);

ALTER TABLE stock_movements DROP CONSTRAINT IF EXISTS stock_movements_type_check;
ALTER TABLE stock_movements ADD CONSTRAINT stock_movements_type_check
    CHECK (movement_type IN ('OPENING_BALANCE', 'RECEIVED', 'PRODUCED', 'RELEASED', 'REJECTED', 'CONSUMED', 'EXPIRED'));
