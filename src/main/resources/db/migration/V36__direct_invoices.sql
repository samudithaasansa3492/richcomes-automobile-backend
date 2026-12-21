-- Direct invoices reference an active customer, without fabricating a workshop job.
ALTER TABLE garage.sales_invoices
    ALTER COLUMN service_job_id DROP NOT NULL,
    ADD COLUMN invoice_type VARCHAR(10) NOT NULL DEFAULT 'NORMAL'
        CHECK (invoice_type IN ('NORMAL','VAT','QT','QNT')),
    ADD COLUMN vat_amount NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (vat_amount >= 0),
    ADD COLUMN store_id BIGINT REFERENCES garage.store_locations(id),
    ADD COLUMN request_id UUID UNIQUE,
    ADD CONSTRAINT invoice_source CHECK (service_job_id IS NOT NULL OR request_id IS NOT NULL);
ALTER TABLE garage.sales_invoice_items
    ADD COLUMN line_discount NUMERIC(19,2) NOT NULL DEFAULT 0 CHECK (line_discount >= 0);
