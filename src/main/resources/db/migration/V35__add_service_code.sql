ALTER TABLE garage.service_items
    ADD COLUMN service_code VARCHAR(50);

UPDATE garage.service_items
SET service_code = 'SVC-' || id
WHERE service_code IS NULL;

ALTER TABLE garage.service_items
    ALTER COLUMN service_code SET NOT NULL;

ALTER TABLE garage.service_items
    ADD CONSTRAINT uq_service_items_service_code
        UNIQUE (service_code);