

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

-- Legacy descriptions remain NULL; do not reconstruct historical values.
ALTER TABLE garage.service_job_parts
    ADD COLUMN IF NOT EXISTS part_description_snapshot VARCHAR(255);

ALTER TABLE garage.service_jobs
    ADD COLUMN appointment_id BIGINT,
    ADD CONSTRAINT independent_job_appointment_unique UNIQUE (appointment_id),
    ADD CONSTRAINT independent_job_appointment_fk FOREIGN KEY (appointment_id)
        REFERENCES garage.appointments(id) ON DELETE RESTRICT;
CREATE SEQUENCE garage.service_job_number_seq AS BIGINT;
SELECT setval('garage.service_job_number_seq',
    COALESCE((SELECT max(substring(job_no from 5)::BIGINT)
        FROM garage.service_jobs WHERE job_no ~ '^JOB-[0-9]+$'), 0) + 1, false);

ALTER TABLE garage.service_categories ADD COLUMN is_active BOOLEAN;
ALTER TABLE garage.service_items
    ADD COLUMN description TEXT,
    ADD COLUMN standard_labour_hours DOUBLE PRECISION,
    ADD COLUMN default_labour_rate NUMERIC(19,2),
    ADD COLUMN is_active BOOLEAN,
    ALTER COLUMN price DROP NOT NULL;
-- Existing legacy price/active state is retained; never invent rates for legacy rows.
ALTER TABLE garage.service_job_items ADD COLUMN service_description_snapshot VARCHAR(255);
