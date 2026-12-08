-- LOCAL DOCKER TESTING ONLY
-- Pending team integration approval.
-- Do not execute against shared Supabase.

BEGIN;

ALTER TABLE garage.service_jobs
    ADD COLUMN IF NOT EXISTS job_no VARCHAR(255),
    ADD COLUMN IF NOT EXISTS assigned_employee_id UUID,
    ADD COLUMN IF NOT EXISTS job_date TIMESTAMP,
    ADD COLUMN IF NOT EXISTS expected_completion_date TIMESTAMP,
    ADD COLUMN IF NOT EXISTS actual_completion_date TIMESTAMP,
    ADD COLUMN IF NOT EXISTS complaint_description TEXT,
    ADD COLUMN IF NOT EXISTS notes TEXT;

-- Backfill job numbers for existing legacy records.
UPDATE garage.service_jobs
SET job_no = 'JOB-' ||
             LPAD(id::TEXT, GREATEST(4, LENGTH(id::TEXT)), '0')
WHERE job_no IS NULL;

-- Preserve the original creation timestamp.
UPDATE garage.service_jobs
SET job_date = created_at
WHERE job_date IS NULL;

ALTER TABLE garage.service_jobs
    ALTER COLUMN job_no SET NOT NULL;

ALTER TABLE garage.service_jobs
    ADD CONSTRAINT uk_service_jobs_job_no
        UNIQUE (job_no);

-- Unversioned pricing proposal for disposable testing only.
-- Legacy descriptions remain NULL; do not reconstruct historical values.
ALTER TABLE garage.service_job_parts
    ADD COLUMN IF NOT EXISTS part_description_snapshot VARCHAR(150);

COMMIT;
