ALTER TABLE garage.suppliers ADD COLUMN fax VARCHAR(60);
ALTER TABLE garage.stock_items
    ADD COLUMN bin_location VARCHAR(100),
    ADD COLUMN vehicle_type VARCHAR(100),
    ADD COLUMN vehicle_models TEXT,
    ADD COLUMN supplier_ids TEXT;
ALTER TABLE garage.grns
    ADD COLUMN invoice_number VARCHAR(100),
    ADD COLUMN purchase_date DATE,
    ADD COLUMN reversal_reason VARCHAR(500),
    ADD COLUMN reversed_at TIMESTAMP,
    ADD COLUMN recorded_by BIGINT REFERENCES garage.user_accounts(id),
    DROP CONSTRAINT chk_grns_status,
    ADD CONSTRAINT chk_grns_status CHECK (status IN ('DRAFT','CONFIRMED','CANCELLED','REVERSED'));
CREATE UNIQUE INDEX grn_supplier_invoice ON garage.grns (supplier_id,upper(trim(invoice_number)))
    WHERE invoice_number IS NOT NULL AND status IN ('DRAFT','CONFIRMED');
ALTER TABLE garage.grn_items
    ADD COLUMN pack_size NUMERIC(12,3),
    ADD COLUMN pack_count INTEGER,
    ADD COLUMN pack_cost NUMERIC(12,2);
