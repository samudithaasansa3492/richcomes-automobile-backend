-- Manual schema update for invoice-first Billing.
-- Apply only after checking the base tables against the finalized local schema.
-- This file is intentionally not run by Spring Boot or applied to shared databases.

BEGIN;

ALTER TABLE garage.sales_invoices
    ALTER COLUMN service_job_id DROP NOT NULL,
    ALTER COLUMN customer_id DROP NOT NULL;

ALTER TABLE garage.sales_invoices
    ADD COLUMN IF NOT EXISTS invoice_type varchar(10) NOT NULL DEFAULT 'NORMAL',
    ADD COLUMN IF NOT EXISTS vat_rate numeric(6,4) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS vat_amount numeric(19,2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS customer_name varchar(150),
    ADD COLUMN IF NOT EXISTS customer_type varchar(20),
    ADD COLUMN IF NOT EXISTS customer_address varchar(255),
    ADD COLUMN IF NOT EXISTS customer_mobile varchar(10),
    ADD COLUMN IF NOT EXISTS customer_city varchar(100),
    ADD COLUMN IF NOT EXISTS vehicle_number varchar(8),
    ADD COLUMN IF NOT EXISTS vehicle_model varchar(80),
    ADD COLUMN IF NOT EXISTS engine_number varchar(80),
    ADD COLUMN IF NOT EXISTS chassis_number varchar(80);

ALTER TABLE garage.sales_invoice_items
    ADD COLUMN IF NOT EXISTS item_code varchar(60),
    ADD COLUMN IF NOT EXISTS discount_amount numeric(19,2) NOT NULL DEFAULT 0;

-- The invoice-first model stores subtotal after discounts. The previous check
-- assumed subtotal was the pre-discount gross and rejected valid invoices.
ALTER TABLE garage.sales_invoices
    DROP CONSTRAINT IF EXISTS chk_sales_invoice_discount;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'garage.sales_invoices'::regclass
          AND conname = 'chk_sales_invoice_type'
    ) THEN
        ALTER TABLE garage.sales_invoices
            ADD CONSTRAINT chk_sales_invoice_type
            CHECK (invoice_type IN ('VAT', 'NORMAL', 'QT', 'QNT'));
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'garage.sales_invoices'::regclass
          AND conname = 'chk_sales_invoice_vat_rate'
    ) THEN
        ALTER TABLE garage.sales_invoices
            ADD CONSTRAINT chk_sales_invoice_vat_rate
            CHECK (vat_rate >= 0 AND vat_rate <= 1);
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'garage.sales_invoices'::regclass
          AND conname = 'chk_sales_invoice_discount'
    ) THEN
        ALTER TABLE garage.sales_invoices
            ADD CONSTRAINT chk_sales_invoice_discount
            CHECK (discount_amount >= 0);
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
        WHERE conrelid = 'garage.sales_invoice_items'::regclass
          AND conname = 'chk_sales_invoice_item_discount'
    ) THEN
        ALTER TABLE garage.sales_invoice_items
            ADD CONSTRAINT chk_sales_invoice_item_discount
            CHECK (discount_amount >= 0);
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_sales_invoices_type_status_date
    ON garage.sales_invoices(invoice_type, status, invoice_date DESC);
CREATE INDEX IF NOT EXISTS idx_sales_invoices_customer_date
    ON garage.sales_invoices(customer_id, invoice_date DESC);

CREATE TABLE IF NOT EXISTS garage.cash_ledger_entries (
    id bigserial PRIMARY KEY,
    payment_id bigint NOT NULL UNIQUE REFERENCES garage.payments(id),
    invoice_id bigint NOT NULL REFERENCES garage.sales_invoices(id),
    entry_type varchar(20) NOT NULL DEFAULT 'RECEIPT',
    amount numeric(19,2) NOT NULL CHECK (amount > 0),
    payment_method varchar(20) NOT NULL,
    reference_no varchar(100),
    reversal_of_entry_id bigint REFERENCES garage.cash_ledger_entries(id),
    created_at timestamp without time zone NOT NULL,
    created_by varchar(150) NOT NULL,
    notes varchar(500),
    CONSTRAINT chk_cash_ledger_entry_type
        CHECK (entry_type IN ('RECEIPT', 'REVERSAL', 'ADJUSTMENT'))
);

CREATE INDEX IF NOT EXISTS idx_cash_ledger_invoice_created
    ON garage.cash_ledger_entries(invoice_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_cash_ledger_created
    ON garage.cash_ledger_entries(created_at DESC);
CREATE INDEX IF NOT EXISTS idx_payments_invoice_date
    ON garage.payments(invoice_id, payment_date DESC);
CREATE INDEX IF NOT EXISTS idx_payments_date
    ON garage.payments(payment_date DESC);

-- Backfill legacy receipts once, preserving their payment timestamps.
-- The unique payment_id constraint makes rerunning this statement safe.
INSERT INTO garage.cash_ledger_entries
    (payment_id, invoice_id, entry_type, amount, payment_method, reference_no,
     created_at, created_by, notes)
SELECT payment.id, payment.invoice_id, 'RECEIPT', payment.amount,
       payment.payment_method, payment.reference_no, payment.payment_date,
       'LEGACY_IMPORT', payment.notes
FROM garage.payments payment
ON CONFLICT (payment_id) DO NOTHING;

COMMIT;
