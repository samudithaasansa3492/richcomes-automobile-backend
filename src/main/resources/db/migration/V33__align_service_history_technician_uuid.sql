-- Richcomes Automobile Management System
-- Member 06: Service History
-- Align technician ID with Employee Management UUID
--
-- IMPORTANT:
-- Do not modify historical V9 migration.
-- Requires team approval before shared database execution.

-- Prevent concurrent writes during migration.
LOCK TABLE garage.service_history
    IN ACCESS EXCLUSIVE MODE;

-- =====================================================
-- 1. SAFETY VALIDATION
-- =====================================================

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM garage.service_history
    ) THEN
        RAISE EXCEPTION
            'Technician UUID migration blocked: existing service history requires verified employee ID mapping.';
    END IF;
END;
$$;

-- =====================================================
-- 2. CONVERT TECHNICIAN ID TO UUID
-- =====================================================

ALTER TABLE garage.service_history
    ALTER COLUMN technician_id TYPE UUID
    USING NULL::UUID;

-- Preserve mandatory technician relationship.

ALTER TABLE garage.service_history
    ALTER COLUMN technician_id SET NOT NULL;

-- =====================================================
-- 3. ADD EMPLOYEE FOREIGN KEY
-- =====================================================

ALTER TABLE garage.service_history
    ADD CONSTRAINT fk_service_history_technician
        FOREIGN KEY (technician_id)
        REFERENCES garage.employees(id);

-- =====================================================
-- 4. ADD TECHNICIAN INDEX
-- =====================================================

CREATE INDEX idx_service_history_technician
    ON garage.service_history(technician_id);

-- =====================================================
-- 5. COLUMN DOCUMENTATION
-- =====================================================

COMMENT ON COLUMN garage.service_history.technician_id
    IS 'UUID of the employee responsible for the vehicle service';