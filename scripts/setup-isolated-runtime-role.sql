-- Runtime grants for the disposable synthetic fixture. Run through its private Unix socket.
\set ON_ERROR_STOP on
BEGIN;
DO $guard$
BEGIN
  IF inet_server_addr() IS NOT NULL OR current_database() <> 'richcomes_context'
     OR current_user <> 'postgres' THEN
    RAISE EXCEPTION 'Use the disposable context runner through its private Unix socket';
  END IF;
END
$guard$;

CREATE ROLE richcomes_runtime NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE
  NOINHERIT NOBYPASSRLS NOREPLICATION;
REVOKE ALL ON DATABASE richcomes_context FROM PUBLIC;
GRANT CONNECT ON DATABASE richcomes_context TO richcomes_runtime;
GRANT USAGE ON SCHEMA garage TO richcomes_runtime;

-- Match the existing access groups for the application tables in the synthetic schema.
DO $setup$
DECLARE
  t text;
  access_mode text;
  seq oid;
BEGIN
  FOR t, access_mode IN SELECT * FROM (VALUES
    ('account_permission_audit','audit'), ('account_permissions','mutable'),
    ('appointments','mutable'), ('audit_logs','audit'), ('customers','mutable'),
    ('cash_ledger_entries','append_only'),
    ('employees','mutable'), ('grn_item_allocations','mutable'), ('grn_items','mutable'),
    ('grns','mutable'), ('notifications','mutable'), ('payments','mutable'),
    ('permissions','read'), ('recovery_challenges','mutable'), ('role_permissions','read'),
    ('roles','lock'), ('sales_invoice_items','mutable'), ('sales_invoices','mutable'),
    ('security_audit_events','audit'), ('service_categories','mutable'), ('service_history','mutable'),
    ('service_items','mutable'), ('service_job_items','mutable'), ('service_job_parts','mutable'),
    ('service_jobs','mutable'), ('service_reminders','mutable'), ('stock_categories','mutable'),
    ('stock_items','mutable'), ('stock_transactions','mutable'), ('store_locations','mutable'),
    ('store_stock_balances','mutable'), ('suppliers','mutable'), ('user_account_roles','mutable'),
    ('user_accounts','mutable'), ('vehicles','mutable')
  ) AS config(name, mode)
  LOOP
    EXECUTE format('ALTER TABLE garage.%I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('GRANT SELECT ON garage.%I TO richcomes_runtime', t);
    EXECUTE format('CREATE POLICY runtime_read ON garage.%I FOR SELECT TO richcomes_runtime USING (true)', t);
    IF access_mode IN ('mutable', 'audit', 'append_only') THEN
      EXECUTE format('GRANT INSERT ON garage.%I TO richcomes_runtime', t);
      EXECUTE format('CREATE POLICY runtime_insert ON garage.%I FOR INSERT TO richcomes_runtime WITH CHECK (true)', t);
    END IF;
    IF access_mode = 'mutable' THEN
      EXECUTE format('GRANT UPDATE, DELETE ON garage.%I TO richcomes_runtime', t);
      EXECUTE format('CREATE POLICY runtime_update ON garage.%I FOR UPDATE TO richcomes_runtime USING (true) WITH CHECK (true)', t);
      EXECUTE format('CREATE POLICY runtime_delete ON garage.%I FOR DELETE TO richcomes_runtime USING (true)', t);
    ELSIF access_mode = 'lock' THEN
      -- SELECT FOR UPDATE requires UPDATE. RLS permits the OWNER lock and rejects edits.
      GRANT UPDATE (id) ON garage.roles TO richcomes_runtime;
      CREATE POLICY runtime_owner_lock ON garage.roles FOR UPDATE TO richcomes_runtime
        USING (code = 'OWNER') WITH CHECK (false);
    END IF;
  END LOOP;

  -- Only serial or identity sequences owned by columns on tables with INSERT access.
  FOR seq IN SELECT s.oid
    FROM pg_class s JOIN pg_namespace n ON n.oid = s.relnamespace
    JOIN pg_depend d ON d.classid = 'pg_class'::regclass AND d.objid = s.oid
                    AND d.refclassid = 'pg_class'::regclass AND d.refobjsubid > 0
                    AND d.deptype IN ('a', 'i')
    WHERE n.nspname = 'garage' AND s.relkind = 'S'
      AND has_table_privilege('richcomes_runtime', d.refobjid, 'INSERT')
  LOOP
    EXECUTE format('GRANT USAGE ON SEQUENCE %s TO richcomes_runtime', seq::regclass);
  END LOOP;
END
$setup$;
COMMIT;
