-- UNALLOCATED DESIGN REHEARSAL ONLY; NOT A FLYWAY MIGRATION.
-- Execute only in the freshly created disposable container owned by
-- scripts/validate-spring-context-isolated.sh. Never execute on Supabase,
-- a shared database, an existing development database, or via a remote tunnel.
-- All DDL and synthetic fixtures are transaction-local and rolled back.
-- This is a proposed subset, not a complete production migration or a
-- substitute for module-owner review. V1-V33 are untouched.
\set ON_ERROR_STOP on
\pset pager off
BEGIN;
SET LOCAL statement_timeout = '30s';
SET LOCAL lock_timeout = '5s';
SET LOCAL search_path = pg_catalog;

DO $guard$
BEGIN
    IF current_database() <> 'richcomes_context'
       OR inet_server_addr() IS NOT NULL OR current_user <> 'postgres' THEN
        RAISE EXCEPTION 'STOP: expected disposable local socket fixture';
    END IF;
    IF (SELECT count(*) FROM public.flyway_schema_history) <> 33
       OR EXISTS (SELECT 1 FROM public.flyway_schema_history
                   WHERE success IS DISTINCT FROM true)
       OR EXISTS (SELECT 1 FROM generate_series(1,33) AS g(v)
                   WHERE NOT EXISTS (SELECT 1 FROM public.flyway_schema_history f
                                     WHERE f.version = g.v::text AND f.success)) THEN
        RAISE EXCEPTION 'STOP: exact successful V1-V33 baseline required';
    END IF;
    IF EXISTS (SELECT 1 FROM garage.notifications) THEN
        RAISE EXCEPTION 'STOP: existing notification retry provenance requires owner decision';
    END IF;
    IF EXISTS (SELECT 1 FROM garage.service_jobs WHERE id <= 0) THEN
        RAISE EXCEPTION 'STOP: invalid legacy job identifiers';
    END IF;
END
$guard$;

-- Lock only disposable fixture tables. The production lock strategy is NOT
-- approved by this rehearsal. Explicit fixture IDs avoid sequence side effects.
LOCK TABLE garage.service_jobs, garage.service_categories, garage.service_items,
           garage.notifications, garage.appointments IN ACCESS EXCLUSIVE MODE;
SELECT count(*) AS original_jobs FROM garage.service_jobs \gset
SELECT count(*) AS original_categories FROM garage.service_categories \gset
SELECT count(*) AS original_items FROM garage.service_items \gset
SELECT count(*) AS original_appointments FROM garage.appointments \gset
SELECT count(*) AS original_notifications FROM garage.notifications \gset

CREATE TEMP TABLE rehearsal_ids ON COMMIT DROP AS
SELECT (SELECT coalesce(max(id),0)::bigint + 1 FROM garage.service_jobs) AS job_id,
       (SELECT coalesce(max(id),0)::bigint + 1 FROM garage.service_categories) AS category_id,
       (SELECT coalesce(max(id),0)::bigint + 1 FROM garage.service_items) AS item_id,
       (SELECT coalesce(max(id),0) + 1 FROM garage.appointments) AS appointment_id;
DO $guard$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_temp.rehearsal_ids
                WHERE job_id > 2147483645 OR category_id > 2147483647
                   OR item_id > 2147483647) THEN
        RAISE EXCEPTION 'STOP: fixture ID capacity';
    END IF;
END
$guard$;
INSERT INTO garage.service_categories(id,name,description)
SELECT category_id,'Synthetic rehearsal category','Preserve legacy description'
FROM pg_temp.rehearsal_ids;
INSERT INTO garage.service_items(id,name,price,category_id)
SELECT item_id,'Synthetic rehearsal service',125.50,category_id
FROM pg_temp.rehearsal_ids;
INSERT INTO garage.service_jobs(id,status,total_amount,created_at)
SELECT job_id,'PENDING',125.50,TIMESTAMP '2026-01-01 10:00:00'
FROM pg_temp.rehearsal_ids;
INSERT INTO garage.appointments(id,customer_name,customer_mobile,vehicle_number,requested_date)
SELECT appointment_id,'Synthetic rehearsal','0700000000','SYNTHETIC',DATE '2026-01-02'
FROM pg_temp.rehearsal_ids;

-- Proposed missing fields (16 mapped gaps after V33 + nullable appointment link).
-- Keep old integer IDs and legacy prices; widening and pricing are unresolved.
ALTER TABLE garage.service_jobs
    ADD COLUMN job_no VARCHAR(255),
    ADD COLUMN assigned_employee_id UUID,
    ADD COLUMN job_date TIMESTAMP,
    ADD COLUMN expected_completion_date TIMESTAMP,
    ADD COLUMN actual_completion_date TIMESTAMP,
    ADD COLUMN complaint_description TEXT,
    ADD COLUMN notes TEXT,
    ADD COLUMN appointment_id BIGINT;

-- Proposed deterministic legacy numbering, not a production numbering allocator.
-- Do not infer historical service times from created_at or invent technicians.
UPDATE garage.service_jobs
SET job_no = 'JOB-' || lpad(id::text,greatest(4,length(id::text)),'0');
ALTER TABLE garage.service_jobs ALTER COLUMN job_no SET NOT NULL;
ALTER TABLE garage.service_jobs
    ADD CONSTRAINT rehearsal_job_number_unique UNIQUE(job_no),
    ADD CONSTRAINT rehearsal_job_appointment_unique UNIQUE(appointment_id),
    ADD CONSTRAINT rehearsal_job_appointment_fk
        FOREIGN KEY(appointment_id) REFERENCES garage.appointments(id) ON DELETE RESTRICT,
    ADD CONSTRAINT rehearsal_job_employee_fk
        FOREIGN KEY(assigned_employee_id) REFERENCES garage.employees(id) ON DELETE RESTRICT;

ALTER TABLE garage.service_categories ADD COLUMN is_active BOOLEAN;
ALTER TABLE garage.service_items
    ADD COLUMN description TEXT,
    ADD COLUMN standard_labour_hours DOUBLE PRECISION,
    ADD COLUMN default_labour_rate NUMERIC(19,2),
    ADD COLUMN is_active BOOLEAN;
-- No fabricated active flags, rates, hours or service_item.price default.
-- Existing price NOT NULL remains: owner must reconcile application writes.

ALTER TABLE garage.notifications
    ADD COLUMN updated_at TIMESTAMP,
    ADD COLUMN retry_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN next_retry_at TIMESTAMPTZ,
    ADD COLUMN provider_message_id VARCHAR(100),
    ADD CONSTRAINT rehearsal_notification_retry_nonnegative CHECK(retry_count >= 0);
-- Empty notifications guard prevents unknown historical retries being set to zero.

DO $assert$
DECLARE f record;
DECLARE n integer;
BEGIN
    SELECT * INTO STRICT f FROM pg_temp.rehearsal_ids;
    IF NOT EXISTS (
        SELECT 1 FROM garage.service_jobs j WHERE j.id=f.job_id
        AND j.job_no='JOB-' || lpad(f.job_id::text,greatest(4,length(f.job_id::text)),'0')
        AND j.status='PENDING' AND j.total_amount=125.50
        AND j.created_at=TIMESTAMP '2026-01-01 10:00:00'
        AND j.job_date IS NULL AND j.assigned_employee_id IS NULL
        AND j.appointment_id IS NULL
    ) THEN RAISE EXCEPTION 'Legacy job preservation failed'; END IF;
    IF NOT EXISTS (
        SELECT 1 FROM garage.service_items i
        JOIN garage.service_categories c ON c.id=i.category_id
        WHERE i.id=f.item_id AND c.id=f.category_id AND i.price=125.50
        AND i.default_labour_rate IS NULL AND i.standard_labour_hours IS NULL
        AND i.is_active IS NULL AND c.is_active IS NULL
        AND c.description='Preserve legacy description'
    ) THEN RAISE EXCEPTION 'Legacy catalogue preservation failed'; END IF;
    -- Multiple walk-ins must remain possible.
    INSERT INTO garage.service_jobs(id,job_no,status) VALUES
      (f.job_id+1,'SYNTHETIC-WALKIN-1','PENDING'),
      (f.job_id+2,'SYNTHETIC-WALKIN-2','PENDING');
    UPDATE garage.service_jobs SET appointment_id=f.appointment_id WHERE id=f.job_id;
    BEGIN
        UPDATE garage.service_jobs SET appointment_id=f.appointment_id WHERE id=f.job_id+1;
        RAISE EXCEPTION 'Duplicate appointment link incorrectly accepted';
    EXCEPTION WHEN unique_violation THEN NULL;
    END;
    BEGIN
        UPDATE garage.service_jobs SET appointment_id=-1 WHERE id=f.job_id+1;
        RAISE EXCEPTION 'Orphan appointment link incorrectly accepted';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;
    BEGIN
        DELETE FROM garage.appointments WHERE id=f.appointment_id;
        RAISE EXCEPTION 'Linked appointment deletion incorrectly accepted';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;
    BEGIN
        UPDATE garage.service_jobs SET job_no='SYNTHETIC-WALKIN-2' WHERE id=f.job_id+1;
        RAISE EXCEPTION 'Duplicate job number incorrectly accepted';
    EXCEPTION WHEN unique_violation THEN NULL;
    END;
    BEGIN
        UPDATE garage.service_jobs
        SET assigned_employee_id='00000000-0000-0000-0000-000000000000'::uuid
        WHERE id=f.job_id;
        RAISE EXCEPTION 'Orphan employee incorrectly accepted';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;
    SELECT count(*) INTO n FROM garage.service_jobs
        WHERE id IN (f.job_id+1,f.job_id+2) AND appointment_id IS NULL;
    IF n<>2 THEN RAISE EXCEPTION 'Walk-in preservation failed'; END IF;
    RAISE NOTICE 'PASS: legacy job/catalogue preservation, multiple walk-ins, unique job and appointment links, restrictive foreign keys';
END
$assert$;

ROLLBACK;

-- Assert the prior schema and affected row counts after DDL rollback.
SELECT 1 / CASE WHEN
    (SELECT count(*) FROM garage.service_jobs)=:original_jobs
    AND (SELECT count(*) FROM garage.service_categories)=:original_categories
    AND (SELECT count(*) FROM garage.service_items)=:original_items
    AND (SELECT count(*) FROM garage.appointments)=:original_appointments
    AND (SELECT count(*) FROM garage.notifications)=:original_notifications
    AND NOT EXISTS (
      SELECT 1 FROM information_schema.columns c JOIN (VALUES
       ('service_jobs','job_no'),('service_jobs','assigned_employee_id'),
       ('service_jobs','job_date'),('service_jobs','expected_completion_date'),
       ('service_jobs','actual_completion_date'),('service_jobs','complaint_description'),
       ('service_jobs','notes'),('service_jobs','appointment_id'),
       ('service_categories','is_active'),('service_items','description'),
       ('service_items','standard_labour_hours'),('service_items','default_labour_rate'),
       ('service_items','is_active'),('notifications','updated_at'),
       ('notifications','retry_count'),('notifications','next_retry_at'),
       ('notifications','provider_message_id')
      ) e(t,cname) ON c.table_name=e.t AND c.column_name=e.cname
      WHERE c.table_schema='garage'
    )
    THEN 1 ELSE 0 END AS rollback_verified;
\echo PASS: disposable schema reconciliation rehearsal rolled back all proposed fields and fixtures
