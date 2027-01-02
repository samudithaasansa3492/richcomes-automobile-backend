# Proposed Vehicle schema requirements

Use the existing PostgreSQL `garage.vehicles` table and preserve vehicle IDs and references. Review the deployed schema separately before approving any production SQL. The repository's historical test schema requires `vehicle_type` and uses the default `NO ACTION` Customer foreign key. The historical fixture already carries exact vehicle-number uniqueness, the customer index, and the finite mileage check. The test runner applies [a guarded fixture adjustment](../scripts/prepare-synthetic-vehicle-fixture.sql) to its disposable database.

| Column or constraint | Required definition |
| --- | --- |
| `id` | Generated `BIGINT` primary key |
| `vehicle_number` | `VARCHAR(8) NOT NULL`, unique, canonical format `^([A-Z]{2,3}\|[0-9]{2,3})-[0-9]{4}$` |
| `customer_id` | `BIGINT NOT NULL REFERENCES garage.customers(id) ON DELETE RESTRICT`, with a non-unique index |
| Optional text | `vehicle_type VARCHAR(50)`, `brand VARCHAR(60)`, `model VARCHAR(80)`, `colour VARCHAR(40)`, `engine_number VARCHAR(80)`, `chassis_number VARCHAR(80)`, `tag_number VARCHAR(50)` |
| `delivery_date` | Nullable `DATE` |
| `current_mileage` | Nullable `DOUBLE PRECISION`, checked for finiteness and non-negative values |
| `status` | `VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'`, checked against `ACTIVE` and `INACTIVE` |
| `created_at`, `updated_at` | `TIMESTAMP WITHOUT TIME ZONE NOT NULL`, maintained by the entity |

The SQL below illustrates the reviewed requirements. Match names against the target catalog and keep equivalent constraints and indexes already present. Verify that existing plates are canonical and unique after normalization, foreign keys have valid customer rows, and stored mileage passes the proposed check.

```sql
ALTER TABLE garage.vehicles
    ALTER COLUMN vehicle_type DROP NOT NULL,
    ALTER COLUMN current_mileage DROP NOT NULL,
    ALTER COLUMN vehicle_number SET NOT NULL,
    ALTER COLUMN customer_id SET NOT NULL,
    ALTER COLUMN status SET NOT NULL,
    ALTER COLUMN status SET DEFAULT 'ACTIVE';

-- Replace the historical FK using its verified catalog name.
ALTER TABLE garage.vehicles
    DROP CONSTRAINT vehicles_customer_id_fkey,
    ADD CONSTRAINT vehicles_customer_id_fkey
        FOREIGN KEY (customer_id) REFERENCES garage.customers(id) ON DELETE RESTRICT;

-- Retain or add equivalent definitions where they are missing.
ALTER TABLE garage.vehicles
    ADD CONSTRAINT uk_vehicle_number UNIQUE (vehicle_number),
    ADD CONSTRAINT chk_vehicle_number_format
        CHECK (vehicle_number ~ '^([A-Z]{2,3}|[0-9]{2,3})-[0-9]{4}$'),
    ADD CONSTRAINT chk_vehicle_mileage
        CHECK (current_mileage IS NULL OR (current_mileage >= 0 AND current_mileage < 'Infinity'::float8)),
    ADD CONSTRAINT chk_vehicle_status CHECK (status IN ('ACTIVE', 'INACTIVE'));

CREATE INDEX idx_vehicles_customer_id ON garage.vehicles(customer_id);
```

The historical Job Card fixture contains `vehicle_id` and `status`, which support the ongoing-work check. It lacks `job_no` and other fields mapped by the current Job Card entity. Member 03 should reconcile the Job Card fixture and its write path before end-to-end Job Card creation acceptance. Combined minimal Vehicle and Customer registration also requires the Customer DTO and schema changes tracked in Customer PR #110.
