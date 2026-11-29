-- V3: supplier portal accounts.
-- A ROLE_SUPPLIER login is linked to exactly one supplier company and can only see that
-- supplier's purchase orders.

ALTER TABLE users ADD COLUMN IF NOT EXISTS supplier_id bigint;

ALTER TABLE users DROP CONSTRAINT IF EXISTS fk_users_supplier;
ALTER TABLE users
    ADD CONSTRAINT fk_users_supplier FOREIGN KEY (supplier_id) REFERENCES suppliers (id);

CREATE INDEX IF NOT EXISTS idx_users_supplier ON users (supplier_id);

-- Allow the new role (databases created by older Hibernate versions may lack this constraint).
ALTER TABLE users DROP CONSTRAINT IF EXISTS users_role_check;
ALTER TABLE users
    ADD CONSTRAINT users_role_check
        CHECK (role IN ('ROLE_MANUFACTURER', 'ROLE_CUSTOMER', 'ROLE_ADMIN', 'ROLE_SUPPLIER'));

-- A supplier login must always be linked to a supplier, and only supplier logins may be.
ALTER TABLE users DROP CONSTRAINT IF EXISTS users_supplier_link_check;
ALTER TABLE users
    ADD CONSTRAINT users_supplier_link_check
        CHECK ((role = 'ROLE_SUPPLIER') = (supplier_id IS NOT NULL));
