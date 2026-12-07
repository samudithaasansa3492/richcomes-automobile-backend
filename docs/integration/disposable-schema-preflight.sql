-- Read-only inspection pack for the central integration contract.
-- NOT a Flyway migration; no schema/data mutations or production approval.
-- Run ONLY inside an independently verified disposable LOCAL PostgreSQL
-- container, from a local Docker daemon, with synthetic data. Never run on
-- either Supabase project, a shared server, or a forwarded database socket.
-- Example after verifying disposable container provenance:
-- docker exec -i <verified-disposable-container-id> psql -X -U postgres -d richcomes_context -v ON_ERROR_STOP=1 < docs/integration/disposable-schema-preflight.sql
-- Do not supply a remote host or inherit PGHOST/PGSERVICE settings.
-- The SQL guard is defense in depth, NOT proof of container provenance.
-- Intended baseline V31 through V33; missing required relations fail closed.
\set ON_ERROR_STOP on
\pset pager off
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL statement_timeout = '30s';
SET LOCAL lock_timeout = '5s';
SET LOCAL search_path = pg_catalog;

-- Abort before inspection unless using expected database, local socket and
-- disposable fixture role. Division by zero intentionally fails the script.
SELECT 1 / CASE WHEN current_database() = 'richcomes_context'
  AND inet_server_addr() IS NULL AND current_user = 'postgres'
  AND current_setting('transaction_read_only') = 'on'
  THEN 1 ELSE 0 END AS local_fixture_guard;

\echo === Flyway history: versions and checksums only ===
SELECT installed_rank, version, description, checksum, success
FROM public.flyway_schema_history ORDER BY installed_rank;

\echo === Schema inventory: relevant mapped fields, types and defaults ===
SELECT table_name, ordinal_position, column_name, data_type, udt_name,
       is_nullable, column_default, character_maximum_length,
       numeric_precision, numeric_scale
FROM information_schema.columns
WHERE table_schema = 'garage' AND table_name IN
 ('customers','vehicles','employees','appointments','service_jobs',
  'service_categories','service_items','service_job_items','service_job_parts',
  'sales_invoices','sales_invoice_items','payments','service_history',
  'audit_logs','notifications','service_reminders')
ORDER BY table_name, ordinal_position;

\echo === Relevant constraints and inbound dependencies ===
SELECT n.nspname AS schema_name, c.relname AS table_name,
       con.conname, con.contype, con.convalidated,
       pg_get_constraintdef(con.oid) AS definition
FROM pg_constraint con
JOIN pg_class c ON c.oid = con.conrelid
JOIN pg_namespace n ON n.oid = c.relnamespace
LEFT JOIN pg_class dest ON dest.oid = con.confrelid
LEFT JOIN pg_namespace dn ON dn.oid = dest.relnamespace
WHERE (n.nspname = 'garage' AND c.relname IN
 ('customers','vehicles','employees','appointments','service_jobs',
  'service_categories','service_items','service_job_items','service_job_parts',
  'sales_invoices','sales_invoice_items','payments','service_history',
  'audit_logs','notifications','service_reminders'))
 OR (dn.nspname = 'garage' AND dest.relname IN
 ('customers','vehicles','employees','appointments','service_jobs',
  'service_categories','service_items','sales_invoices','service_history'))
ORDER BY n.nspname, c.relname, con.conname;

\echo === Index definitions ===
SELECT tablename, indexname, indexdef FROM pg_indexes
WHERE schemaname = 'garage' AND tablename IN
 ('customers','vehicles','appointments','service_jobs','service_categories',
  'service_items','service_job_items','service_job_parts','sales_invoices',
  'sales_invoice_items','payments','service_history','audit_logs',
  'notifications','service_reminders')
ORDER BY tablename, indexname;

\echo === Mapped-field presence (16 central baseline gaps + appointment link) ===
WITH expected(table_name, column_name) AS (VALUES
 ('service_jobs','job_no'),('service_jobs','assigned_employee_id'),
 ('service_jobs','job_date'),('service_jobs','expected_completion_date'),
 ('service_jobs','actual_completion_date'),('service_jobs','complaint_description'),
 ('service_jobs','notes'),('service_items','description'),
 ('service_items','standard_labour_hours'),('service_items','default_labour_rate'),
 ('service_items','is_active'),('service_categories','is_active'),
 ('notifications','updated_at'),('notifications','retry_count'),
 ('notifications','next_retry_at'),('notifications','provider_message_id'),
 ('service_jobs','appointment_id'))
SELECT e.table_name, e.column_name,
       CASE WHEN c.column_name IS NULL THEN 'MISSING' ELSE 'PRESENT' END AS presence,
       c.data_type, c.is_nullable
FROM expected e LEFT JOIN information_schema.columns c
 ON c.table_schema = 'garage' AND c.table_name = e.table_name
 AND c.column_name = e.column_name
ORDER BY e.table_name, e.column_name;

\echo === Aggregate legacy checks (no customer identifiers or raw references) ===
SELECT 'jobs_total' AS metric, count(*) AS affected FROM garage.service_jobs
UNION ALL SELECT 'jobs_null_customer', count(*) FROM garage.service_jobs WHERE customer_id IS NULL
UNION ALL SELECT 'jobs_null_vehicle', count(*) FROM garage.service_jobs WHERE vehicle_id IS NULL
UNION ALL SELECT 'jobs_orphan_customer', count(*) FROM garage.service_jobs j
 WHERE j.customer_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM garage.customers c WHERE c.id=j.customer_id)
UNION ALL SELECT 'jobs_orphan_vehicle', count(*) FROM garage.service_jobs j
 WHERE j.vehicle_id IS NOT NULL AND NOT EXISTS (SELECT 1 FROM garage.vehicles v WHERE v.id=j.vehicle_id)
UNION ALL SELECT 'jobs_unknown_status', count(*) FROM garage.service_jobs
 WHERE status IS NULL OR status NOT IN ('PENDING','IN_PROGRESS','COMPLETED','CLOSED','CANCELLED')
UNION ALL SELECT 'jobs_missing_created_at', count(*) FROM garage.service_jobs WHERE created_at IS NULL
UNION ALL SELECT 'jobs_near_integer_limit', count(*) FROM garage.service_jobs WHERE id >= 2147480000
UNION ALL SELECT 'job_items_missing_price_or_quantity', count(*) FROM garage.service_job_items
 WHERE labour_hours IS NULL OR labour_rate IS NULL OR total_amount IS NULL
UNION ALL SELECT 'job_parts_missing_price_or_quantity', count(*) FROM garage.service_job_parts
 WHERE quantity IS NULL OR unit_price IS NULL OR total_amount IS NULL
UNION ALL SELECT 'invoices_duplicate_active_job_groups', count(*) FROM
 (SELECT service_job_id FROM garage.sales_invoices WHERE status <> 'CANCELLED'
  GROUP BY service_job_id HAVING count(*) > 1) d
UNION ALL SELECT 'invoices_issued_or_paid_missing_number', count(*) FROM garage.sales_invoices
 WHERE status IN ('ISSUED','PAID') AND nullif(btrim(invoice_no),'') IS NULL
UNION ALL SELECT 'invoices_zero_total', count(*) FROM garage.sales_invoices WHERE total_amount = 0
UNION ALL SELECT 'invoices_unsettled_or_inconsistent_paid', count(*) FROM garage.sales_invoices i
 WHERE i.status='PAID' AND i.total_amount <> (SELECT coalesce(sum(p.amount),0) FROM garage.payments p WHERE p.invoice_id=i.id)
UNION ALL SELECT 'invoices_overpaid', count(*) FROM garage.sales_invoices i
 WHERE i.total_amount < (SELECT coalesce(sum(p.amount),0) FROM garage.payments p WHERE p.invoice_id=i.id)
UNION ALL SELECT 'payments_blank_reference', count(*) FROM garage.payments
 WHERE nullif(btrim(reference_no),'') IS NULL
UNION ALL SELECT 'payments_duplicate_trimmed_reference_per_invoice_groups', count(*) FROM
 (SELECT invoice_id,btrim(reference_no) FROM garage.payments
  WHERE nullif(btrim(reference_no),'') IS NOT NULL
  GROUP BY invoice_id,btrim(reference_no) HAVING count(*)>1) d
UNION ALL SELECT 'history_total', count(*) FROM garage.service_history
UNION ALL SELECT 'history_orphan_job', count(*) FROM garage.service_history h
 WHERE NOT EXISTS (SELECT 1 FROM garage.service_jobs j WHERE j.id=h.job_id)
UNION ALL SELECT 'history_orphan_vehicle', count(*) FROM garage.service_history h
 WHERE NOT EXISTS (SELECT 1 FROM garage.vehicles v WHERE v.id=h.vehicle_id);

\echo === V33 safety gate (nonempty pre-V33 history requires mapping) ===
SELECT CASE
 WHEN NOT EXISTS (SELECT 1 FROM public.flyway_schema_history WHERE version='33' AND success)
  AND EXISTS (SELECT 1 FROM garage.service_history)
 THEN 'STOP: populated pre-V33 history; separate verified mapping/recovery required'
 WHEN NOT EXISTS (SELECT 1 FROM public.flyway_schema_history WHERE version='33' AND success)
 THEN 'V33 not applied; no history rows observed; separate migration approval still required'
 ELSE 'V33 recorded successful; verify technician column/FK inventory and historical provenance'
 END AS history_gate;

-- No automated release verdict: counts require joint review; legacy unknowns
-- must not be filled with fabricated values. No data has been modified.
ROLLBACK;
