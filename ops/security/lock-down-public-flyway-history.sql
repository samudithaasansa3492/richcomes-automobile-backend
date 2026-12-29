-- Operator-only protection for the legacy migration-history table when present.
-- Obtain DBA approval, verify recoverability and use a planned maintenance window.
-- Coordinate exclusive access to the table before making this change.
-- Keep credentials out of command arguments, terminal history, logs and source control.

BEGIN;
SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '30s';

DO $guard$
DECLARE
  actual_owner text;
BEGIN
  SELECT pg_get_userbyid(c.relowner) INTO actual_owner
    FROM pg_class c WHERE c.oid = to_regclass('public.flyway_schema_history');
  IF actual_owner IS NULL THEN
    RAISE EXCEPTION 'Flyway history table is missing; refusing migration-history hardening';
  END IF;
  IF current_user <> actual_owner THEN
    RAISE EXCEPTION 'Must run as Flyway history table owner; refusing';
  END IF;
END
$guard$;

REVOKE ALL PRIVILEGES ON TABLE public.flyway_schema_history
  FROM PUBLIC, anon, authenticated;
ALTER TABLE public.flyway_schema_history ENABLE ROW LEVEL SECURITY;

DO $verify$
BEGIN
  IF NOT (SELECT relrowsecurity FROM pg_class
          WHERE oid='public.flyway_schema_history'::regclass)
     OR has_table_privilege('anon','public.flyway_schema_history','SELECT')
     OR has_table_privilege('authenticated','public.flyway_schema_history','SELECT') THEN
    RAISE EXCEPTION 'Browser roles can still read migration history; rolling back';
  END IF;
END
$verify$;
COMMIT;

-- The owner retains access under non-FORCE RLS. Keep browser SELECT policies absent.
